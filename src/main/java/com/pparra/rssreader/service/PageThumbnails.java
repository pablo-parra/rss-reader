package com.pparra.rssreader.service;

import com.pparra.rssreader.domain.Article;
import com.pparra.rssreader.domain.Source;
import com.pparra.rssreader.fetch.ChallengeDetector;
import com.pparra.rssreader.fetch.ContentExtractor;
import com.pparra.rssreader.fetch.FetchedPage;
import com.pparra.rssreader.fetch.HttpFetcher;
import com.pparra.rssreader.repository.ArticleRepository;
import java.io.IOException;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

/**
 * Gives a dashboard thumbnail to articles whose feed item has none, from the image their page declares
 * (og:image / twitter:image). A few pages per source per fetch, newest first, so older articles fill in over a few
 * fetches. An image another article of the source already uses (or that several pages declare) is the site's logo,
 * not the article's, and is skipped. A page that answered is not loaded again; a network error is retried next time.
 */
@Component
public class PageThumbnails {

    private static final Logger log = LoggerFactory.getLogger(PageThumbnails.class);

    static final int PER_SOURCE = 10;
    private static final int MAX_PARALLEL_PAGES = 4;

    private final ArticleRepository articles;
    private final HttpFetcher http;

    public PageThumbnails(ArticleRepository articles, HttpFetcher http) {
        this.articles = articles;
        this.http = http;
    }

    /** Looks up thumbnails for the given sources; returns how many articles got one. Never throws. */
    public int fill(List<Source> sources) {
        int found = 0;
        for (Source source : sources) {
            try {
                found += fill(source);
            } catch (RuntimeException e) {
                log.warn("Looking up thumbnails for '{}' failed: {}", source.getName(), e.getMessage());
            }
        }
        return found;
    }

    private int fill(Source source) {
        List<Article> candidates = articles.findThumbnailCandidates(source.getId(), PageRequest.of(0, PER_SOURCE));
        if (candidates.isEmpty()) {
            return 0;
        }
        Map<Article, Optional<String>> images = lookUp(candidates);
        Map<String, Integer> declaredBy = new HashMap<>();
        images.values().forEach(image -> image.ifPresent(url -> declaredBy.merge(url, 1, Integer::sum)));

        Instant now = Instant.now();
        int found = 0;
        for (Map.Entry<Article, Optional<String>> entry : images.entrySet()) {
            Article article = entry.getKey();
            String image = entry.getValue().orElse(null);
            if (image != null && declaredBy.get(image) == 1
                    && !articles.existsBySourceIdAndImageUrl(source.getId(), image)) {
                article.useImageIfMissing(image);
                found++;
            }
            article.markImageChecked(now);
            articles.save(article);
        }
        return found;
    }

    /** The image each page declares (empty when it declares none); articles whose page could not be loaded are left out. */
    private Map<Article, Optional<String>> lookUp(List<Article> candidates) {
        Map<Article, Future<Optional<String>>> pending = new LinkedHashMap<>();
        Semaphore slots = new Semaphore(MAX_PARALLEL_PAGES);
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (Article article : candidates) {
                pending.put(article, pool.submit(() -> pageImage(article.getUrl(), slots)));
            }
        }
        Map<Article, Optional<String>> images = new LinkedHashMap<>();
        pending.forEach((article, future) -> {
            try {
                images.put(article, future.get());
            } catch (ExecutionException e) {
                log.debug("No thumbnail for {}: {}", article.getUrl(), e.getCause().getMessage());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        return images;
    }

    private Optional<String> pageImage(String url, Semaphore slots) throws IOException, InterruptedException {
        slots.acquire();
        try {
            FetchedPage page = http.get(url);
            if (!page.isSuccess() || ChallengeDetector.isChallenge(page)) {
                return Optional.empty();
            }
            return Optional.ofNullable(ContentExtractor.pageImage(page.body(), page.finalUrl()));
        } finally {
            slots.release();
        }
    }
}

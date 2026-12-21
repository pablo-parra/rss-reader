package com.pparra.rssreader.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.pparra.rssreader.domain.Article;
import com.pparra.rssreader.domain.Source;
import com.pparra.rssreader.domain.SourceType;
import com.pparra.rssreader.fetch.FetchedPage;
import com.pparra.rssreader.fetch.HttpFetcher;
import com.pparra.rssreader.repository.ArticleRepository;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;

class PageThumbnailsTest {

    private final ArticleRepository articles = mock(ArticleRepository.class);
    private final HttpFetcher http = mock(HttpFetcher.class);
    private final PageThumbnails thumbnails = new PageThumbnails(articles, http);
    private final Source source = new Source("https://blog.com", "Blog", SourceType.RSS, null, Instant.now());

    @BeforeEach
    void noImagesYet() {
        when(articles.existsBySourceIdAndImageUrl(any(), anyString())).thenReturn(false);
    }

    private static Article article(String path) {
        return new Article(1L, "https://blog.com/" + path, path, null, Instant.now());
    }

    private void page(String path, String head) throws IOException {
        String url = "https://blog.com/" + path;
        when(http.get(url)).thenReturn(new FetchedPage(200, "text/html",
                "<html><head>" + head + "</head><body><p>Text</p></body></html>", url, Map.of()));
    }

    private void candidates(Article... list) {
        when(articles.findThumbnailCandidates(any(), any(Pageable.class))).thenReturn(List.of(list));
    }

    @Test
    void usesTheImageThePageDeclares() throws IOException {
        Article post = article("post");
        candidates(post);
        page("post", "<meta property=\"og:image\" content=\"/img/post.jpg\">");

        assertThat(thumbnails.fill(List.of(source))).isEqualTo(1);

        assertThat(post.getImageUrl()).isEqualTo("https://blog.com/img/post.jpg");
        assertThat(post.getImageCheckedAt()).isNotNull();
        verify(articles).save(post);
    }

    @Test
    void skipsAnImageSeveralPagesDeclare() throws IOException {
        Article first = article("first");
        Article second = article("second");
        candidates(first, second);
        page("first", "<meta property=\"og:image\" content=\"https://blog.com/logo.png\">");
        page("second", "<meta property=\"og:image\" content=\"https://blog.com/logo.png\">");

        assertThat(thumbnails.fill(List.of(source))).isZero();

        assertThat(first.getImageUrl()).isNull();
        assertThat(second.getImageUrl()).isNull();
        assertThat(first.getImageCheckedAt()).isNotNull();
    }

    @Test
    void skipsAnImageAnotherArticleOfTheSourceAlreadyUses() throws IOException {
        Article post = article("post");
        candidates(post);
        page("post", "<meta property=\"og:image\" content=\"https://blog.com/logo.png\">");
        when(articles.existsBySourceIdAndImageUrl(any(), eq("https://blog.com/logo.png"))).thenReturn(true);

        thumbnails.fill(List.of(source));

        assertThat(post.getImageUrl()).isNull();
    }

    @Test
    void marksAPageWithoutImageAsCheckedSoItIsNotLoadedAgain() throws IOException {
        Article post = article("post");
        candidates(post);
        page("post", "<title>No image</title>");

        thumbnails.fill(List.of(source));

        assertThat(post.getImageUrl()).isNull();
        assertThat(post.getImageCheckedAt()).isNotNull();
        verify(articles).save(post);
    }

    @Test
    void retriesAPageThatCouldNotBeLoaded() throws IOException {
        Article post = article("post");
        candidates(post);
        when(http.get(anyString())).thenThrow(new IOException("timeout"));

        thumbnails.fill(List.of(source));

        assertThat(post.getImageCheckedAt()).isNull();
        verify(articles, never()).save(any());
    }

    @Test
    void asksForAtMostTenArticlesPerSource() {
        candidates();

        thumbnails.fill(List.of(source));

        verify(articles).findThumbnailCandidates(any(), eq(Pageable.ofSize(PageThumbnails.PER_SOURCE)));
    }
}

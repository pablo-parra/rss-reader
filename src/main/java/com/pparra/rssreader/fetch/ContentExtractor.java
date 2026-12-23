package com.pparra.rssreader.fetch;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.internal.StringUtil;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.safety.Safelist;
import org.jsoup.select.Elements;
import org.springframework.stereotype.Component;

@Component
public class ContentExtractor {

    private static final int MIN_CONTAINER_CHARS = 200;
    private static final double MAX_REMOVABLE_SHARE = 0.5;
    private static final int MAX_LINK_BLOCK_CHARS = 1500;
    private static final double LINK_DENSITY_LIMIT = 0.6;
    private static final int MIN_IMAGE_SIDE = 50;

    private static final Pattern NOT_FREE =
            Pattern.compile("\"isAccessibleForFree\"\\s*:\\s*\"?false\"?", Pattern.CASE_INSENSITIVE);
    private static final Pattern TRACKING_IMAGE =
            Pattern.compile("(?i)(pixel|tracking|spacer|beacon|(?<!\\d)1x1(?!\\d)|blank\\.gif|gravatar\\.com)");

    private static final List<String> PAYWALL_MARKERS = List.of(
            "subscribe to continue",
            "subscribe to read",
            "already a subscriber",
            "sign in to continue reading",
            "continue reading with a subscription",
            "this article is for subscribers",
            "suscríbete",
            "para seguir leyendo",
            "abonnez-vous",
            "paywall");

    private static final String BODY_SELECTORS = "[itemprop=articleBody], .entry-content, .post-content, "
            + ".article-body, .article__body, .story-body, .post-body, .article-content, #article-body";
    private static final String FEATURED_IMAGES = "img.wp-post-image, .post-thumbnail img, .featured-image img, "
            + ".entry-thumbnail img, .wp-block-post-featured-image img, [itemprop=image] img, img[itemprop=image]";
    private static final String STRIP_TAGS = "script, style, noscript, template, iframe, form, button, input, select, "
            + "textarea, svg, canvas, nav, aside, footer, dialog, audio, video, object, embed";
    private static final String HIDDEN = "[hidden], [aria-hidden=true], [style*=display:none], [style*=display: none]";
    private static final String LANDMARKS =
            "[role=complementary], [role=navigation], [role=banner], [role=contentinfo], [role=search]";

    private static final Set<String> NOISE_TOKENS = Set.of(
            "related", "recommended", "recommendations", "recirculation", "trending", "popular",
            "share", "shares", "sharing", "social", "follow",
            "newsletter", "subscribe", "signup",
            "comment", "comments", "respond",
            "promo", "promoted", "sponsor", "sponsored", "ad", "ads", "advert", "advertisement", "outbrain", "taboola",
            "sidebar", "widget", "widgets", "toolbar", "breadcrumb", "breadcrumbs", "pagination", "pager",
            "nav", "navigation", "menu", "skip",
            "tags", "taglist", "byline", "bio", "meta", "footer",
            "cookie", "cookies", "consent", "modal", "popup");

    private static final Set<String> IMAGE_NOISE_TOKENS =
            Set.of("avatar", "icon", "logo", "emoji", "sprite", "badge", "gravatar", "placeholder",
                    "author", "journalist", "byline", "profile");

    private static final Set<String> NOT_A_PORTRAIT_TOKENS =
            Set.of("icon", "logo", "emoji", "sprite", "badge", "placeholder");

    private static final List<String> NOISE_HEADINGS = List.of(
            "related", "related articles", "related posts", "related stories", "related reading",
            "read more", "read next", "read also", "also read", "more from", "more stories",
            "you may also like", "you might also like", "recommended", "recommended for you",
            "share", "share this", "share this article", "share this post", "share on", "follow us",
            "newsletter", "subscribe", "leave a comment", "leave a reply", "comments", "about the author",
            "tags", "tagged", "filed under",
            "noticias relacionadas", "artículos relacionados", "relacionados", "lee también", "lee más",
            "te puede interesar", "también te puede interesar", "comparte", "compartir", "comentarios",
            "deja un comentario", "suscríbete", "sobre el autor", "etiquetas", "el redactor recomienda");

    /**
     * More titles of recommendation boxes. An author could use them too, so they count only as the exact title of a
     * block of links to the same site.
     */
    private static final Set<String> LINK_BOX_TITLES = Set.of(
            "te recomendamos", "recomendamos", "recomendado", "recomendados", "noticias recomendadas",
            "la redacción recomienda", "el editor recomienda", "nuestros recomendados", "contenido relacionado",
            "contenidos relacionados", "entradas relacionadas", "temas relacionados", "información relacionada",
            "más sobre este tema", "más noticias", "otras noticias", "últimas noticias",
            "lo más leído", "lo más visto", "las más leídas", "más leídas", "no te pierdas", "no te lo pierdas",
            "sigue leyendo", "seguir leyendo", "te puede gustar", "puede interesarte", "quizá te interese",
            "quizás te interese",
            "editor's picks", "editors' picks", "the editor recommends", "our recommendations", "more on this",
            "more on this story", "more on this topic", "most read", "most popular", "latest news", "don't miss",
            "keep reading", "continue reading", "up next", "what to read next", "you might like", "you may like");

    private static final Pattern ARCHIVED_LINK = Pattern.compile("^https?://archive\\.[a-z]+/o/[^/]+/");
    private static final Pattern HOST = Pattern.compile("^https?://(?:[^/?#]*\\.)?([^./?#:]+\\.[^./?#:]+)(?::\\d+)?(?:[/?#]|$)");

    private static final Set<String> PRUNABLE_TAGS = Set.of(
            "div", "section", "p", "ul", "ol", "li", "span", "figure", "figcaption", "a", "blockquote", "header",
            "h2", "h3", "h4", "h5", "h6", "strong", "em", "b", "i");

    private static final Set<String> INLINE_TAGS = Set.of(
            "a", "span", "strong", "em", "b", "i", "u", "s", "br", "code", "sub", "sup", "small", "mark", "abbr",
            "cite", "q", "time", "del", "ins");

    private static final Safelist SAFELIST = Safelist.relaxed()
            .addTags("figure", "figcaption", "aside")
            .addAttributes("div", "role")
            .addEnforcedAttribute("a", "rel", "nofollow noopener noreferrer")
            .addEnforcedAttribute("a", "target", "_blank")
            .addEnforcedAttribute("img", "loading", "lazy")
            .addEnforcedAttribute("img", "referrerpolicy", "no-referrer");

    public ExtractedContent extract(String html, String baseUrl) {
        return extract(html, baseUrl, baseUrl, Map.of());
    }

    /**
     * @param articleUrl the article's own URL, which a snapshot's {@code baseUrl} is not
     * @param knownImages images by caption (from another copy of the page), used where this copy lost the image
     */
    public ExtractedContent extract(String html, String baseUrl, String articleUrl, Map<String, String> knownImages) {
        Document doc = Jsoup.parse(html, baseUrl);
        boolean declaredPaywalled = doc.select("script[type=application/ld+json]").stream()
                .anyMatch(script -> NOT_FREE.matcher(script.data()).find());

        String pageImage = pageImage(doc);
        // Collected before stripping: the usable image of a lazy-loaded figure may sit in its <noscript>.
        Map<String, String> captionedImages = CaptionedImages.find(doc);
        Map<String, String> images = new HashMap<>(knownImages);
        images.putAll(captionedImages);
        Map<String, String> authorPhotos = AuthorPhotos.find(doc);

        doc.select(STRIP_TAGS).remove();
        Element container = pickContainer(doc);

        String lower = container.text().toLowerCase(Locale.ROOT);
        boolean markers = PAYWALL_MARKERS.stream().anyMatch(lower::contains);

        prependFeaturedImage(container);
        cleanContainer(container, articleUrl, images, authorPhotos);

        String clean = Jsoup.clean(container.html(), baseUrl, SAFELIST);
        return new ExtractedContent(clean, container.text().length(), declaredPaywalled, markers, pageImage, captionedImages);
    }

    /** Applies the newer clean-ups to content that was extracted earlier, when its page can no longer be loaded. */
    public String refresh(String extracted, String baseUrl, Map<String, String> knownImages) {
        Element body = Jsoup.parseBodyFragment(extracted, baseUrl).body();
        cutAfterNoiseHeadings(body, Math.max(1, body.text().length()), baseUrl);
        BoilerplateRemover.remove(body);
        CaptionedImages.repair(body, knownImages);
        MetadataMarker.movePhotosOutOfMetadata(body);
        AuthorPhotos.place(body, AuthorPhotos.find(body));
        SummaryMarker.mark(body);
        pruneEmpty(body);
        return Jsoup.clean(body.html(), baseUrl, SAFELIST);
    }

    /** The main image a whole HTML page declares, resolved against its URL, or null; see {@link #pageImage(Document)}. */
    public static String pageImage(String html, String baseUrl) {
        return html == null || html.isBlank() ? null : pageImage(Jsoup.parse(html, baseUrl));
    }

    /** The main image the page itself declares (Open Graph, then Twitter card), as an absolute http(s) URL, or null. */
    private static String pageImage(Document doc) {
        for (String selector : List.of("meta[property=og:image]", "meta[name=og:image]", "meta[name=twitter:image]",
                "meta[property=twitter:image]")) {
            Element meta = doc.selectFirst(selector);
            if (meta == null) {
                continue;
            }
            String absolute = meta.absUrl("content");
            if (absolute.startsWith("http://") || absolute.startsWith("https://")) {
                return absolute;
            }
        }
        return null;
    }

    /** Whether extracted content already shows its author (so the reader need not repeat it under the title). */
    public static boolean hasByline(String html) {
        return html != null && !html.isBlank() && MetadataMarker.hasByline(Jsoup.parseBodyFragment(html).body());
    }

    /** First usable content image of an HTML fragment (absolute URL), or null; used for dashboard thumbnails. */
    public static String firstImageUrl(String html, String baseUrl) {
        if (html == null || html.isBlank()) {
            return null;
        }
        for (Element image : Jsoup.parse(html, baseUrl).select("img")) {
            String src = realImageUrl(image);
            if (src.isBlank() || isNotContentImage(image, src)) {
                continue;
            }
            image.attr("src", src);
            String absolute = image.absUrl("src");
            if (absolute.startsWith("http://") || absolute.startsWith("https://")) {
                return absolute;
            }
        }
        return null;
    }

    /**
     * Themes often render the featured image in the article header, outside the body container. Show it first,
     * unless the body already contains it or it sits inside a noise block (related posts, sidebars...).
     */
    private static void prependFeaturedImage(Element container) {
        Element scope = container.parents().stream().filter(p -> p.tagName().equals("article")).findFirst().orElse(null);
        if (scope == null) {
            return;
        }
        List<Element> order = scope.select("*");
        int containerIndex = order.indexOf(container);
        for (Element candidate : scope.select(FEATURED_IMAGES)) {
            if (order.indexOf(candidate) > containerIndex || candidate.parents().contains(container)
                    || insideNoiseWithin(candidate, scope)) {
                continue;
            }
            String src = realImageUrl(candidate);
            if (src.isBlank() || isNotContentImage(candidate, src)) {
                continue;
            }
            boolean alreadyInBody = container.select("img").stream().anyMatch(i -> realImageUrl(i).equals(src));
            if (!alreadyInBody) {
                Element figure = new Element("figure");
                figure.appendChild(new Element("img").attr("src", src).attr("alt", candidate.attr("alt")));
                container.prependChild(figure);
            }
            return;
        }
    }

    private static boolean insideNoiseWithin(Element element, Element scope) {
        for (Element parent = element.parent(); parent != null && parent != scope; parent = parent.parent()) {
            if (hasToken(parent, NOISE_TOKENS)) {
                return true;
            }
        }
        return false;
    }

    private static Element pickContainer(Document doc) {
        Element body = longestText(doc.select(BODY_SELECTORS));
        if (body != null && body.text().length() >= MIN_CONTAINER_CHARS) {
            return body;
        }
        Element article = longestText(doc.select("article"));
        if (article != null && article.text().length() >= MIN_CONTAINER_CHARS) {
            return article;
        }
        Element main = doc.selectFirst("main");
        if (main != null && main.text().length() >= MIN_CONTAINER_CHARS) {
            return main;
        }
        Element best = doc.body();
        int bestScore = 0;
        for (Element candidate : doc.select("div, section")) {
            int score = candidate.children().stream()
                    .filter(child -> child.tagName().equals("p"))
                    .mapToInt(child -> child.text().length())
                    .sum();
            if (score > bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        return best;
    }

    private static Element longestText(Elements candidates) {
        Element best = null;
        for (Element candidate : candidates) {
            if (best == null || candidate.text().length() > best.text().length()) {
                best = candidate;
            }
        }
        return best;
    }

    private static void cleanContainer(
            Element container, String articleUrl, Map<String, String> images, Map<String, String> authorPhotos) {
        int total = Math.max(1, container.text().length());

        container.select("h1").remove();
        removeDescendants(container, container.select(HIDDEN + ", " + LANDMARKS));
        removeNoiseByAttributes(container, total);
        cutAfterNoiseHeadings(container, total, articleUrl);
        removeLinkHeavyBlocks(container, total);
        BoilerplateRemover.remove(container);
        restoreParagraphs(container);
        RepeatedTextRemover.remove(container);
        cleanImages(container);
        CaptionedImages.repair(container, images);
        pruneEmpty(container);
        MetadataMarker.mark(container, authorPhotos);
        SummaryMarker.mark(container);
    }

    private static void removeDescendants(Element container, Elements doomed) {
        for (Element element : doomed) {
            if (element != container && element.parent() != null) {
                element.remove();
            }
        }
    }

    private static boolean removable(Element element, Element container, int total) {
        return element != container && element.parent() != null && element.text().length() <= total * MAX_REMOVABLE_SHARE;
    }

    private static void removeNoiseByAttributes(Element container, int total) {
        for (Element element : new ArrayList<>(container.getAllElements())) {
            if (hasToken(element, NOISE_TOKENS) && removable(element, container, total)) {
                element.remove();
            }
        }
    }

    private static boolean hasToken(Element element, Set<String> tokens) {
        String attributes = element.className() + " " + element.id();
        String spaced = attributes.replaceAll("([a-z0-9])([A-Z])", "$1 $2").toLowerCase(Locale.ROOT);
        for (String token : spaced.split("[^a-z0-9]+")) {
            if (tokens.contains(token)) {
                return true;
            }
        }
        return false;
    }

    private static void cutAfterNoiseHeadings(Element container, int total, String articleUrl) {
        for (Element element : new ArrayList<>(container.select("h2, h3, h4, h5, h6, p, strong, b, div, span, label"))) {
            if (element == container || element.parent() == null) {
                continue;
            }
            boolean noiseHeading = isNoiseHeading(element);
            if (!noiseHeading && !LINK_BOX_TITLES.contains(headingText(element))) {
                continue;
            }
            Element title = outermostWithSameText(element, container);
            List<Element> doomed = new ArrayList<>();
            if (noiseHeading && title == element) {
                doomed.add(element);
                doomed.addAll(element.nextElementSiblings());
            } else {
                // The title sits in a header of its own, or is not proof enough by itself: what follows must be links
                // to the same site, so a list the author wrote (books, records...) stays.
                Element box = title.nextElementSiblings().stream().filter(e -> !e.text().isBlank()).findFirst().orElse(null);
                if (box != null && linksMostlyTo(articleUrl, box)) {
                    doomed.add(title);
                    doomed.add(box);
                } else if (noiseHeading) {
                    doomed.add(element);
                }
            }
            int doomedText = doomed.stream().mapToInt(e -> e.text().length()).sum();
            if (doomedText <= total * MAX_REMOVABLE_SHARE) {
                doomed.forEach(Element::remove);
            }
        }
    }

    private static Element outermostWithSameText(Element element, Element container) {
        Element top = element;
        while (top.parent() != null && top.parent() != container && top.parent().text().trim().equals(element.text().trim())) {
            top = top.parent();
        }
        return top;
    }

    private static boolean linksMostlyTo(String articleUrl, Element box) {
        String site = siteOf(articleUrl);
        Elements links = box.select("a[href]");
        long same = links.stream().filter(link -> !site.isEmpty() && site.equals(siteOf(link.absUrl("href")))).count();
        return same > 0 && same * 2 >= links.size();
    }

    /** The last two labels of the URL's host ("blogs.example.com" is "example.com"), looking through archive.ph links. */
    private static String siteOf(String url) {
        String original = ARCHIVED_LINK.matcher(url).replaceFirst("");
        var host = HOST.matcher(original);
        return host.find() ? host.group(1).toLowerCase(Locale.ROOT) : "";
    }

    private static String headingText(Element element) {
        return element.text().trim().toLowerCase(Locale.ROOT).replace('’', '\'').replaceAll("[:：.…]+$", "").trim();
    }

    private static boolean isNoiseHeading(Element element) {
        String text = headingText(element);
        if (text.isEmpty() || text.length() > 60) {
            return false;
        }
        boolean heading = element.tagName().matches("h[2-6]");
        for (String phrase : NOISE_HEADINGS) {
            if (text.equals(phrase) || (heading && text.startsWith(phrase + " "))) {
                return true;
            }
        }
        return false;
    }

    private static void removeLinkHeavyBlocks(Element container, int total) {
        for (Element element : new ArrayList<>(container.select("ul, ol, div, section, table"))) {
            if (!removable(element, container, total)) {
                continue;
            }
            int length = element.text().length();
            Elements links = element.select("a[href]");
            if (length == 0 || length > MAX_LINK_BLOCK_CHARS || links.size() < 2) {
                continue;
            }
            int linkLength = links.stream().mapToInt(link -> link.text().length()).sum();
            if ((double) linkLength / length > LINK_DENSITY_LIMIT) {
                element.remove();
            }
        }
    }

    /**
     * archive.ph snapshots (and some sites) render paragraphs as plain {@code div}s. A div that holds only text and
     * inline markup is a paragraph, so it becomes a {@code p}: it gets paragraph spacing and the repeated-text check.
     */
    private static void restoreParagraphs(Element container) {
        for (Element div : container.select("div")) {
            if (div != container && !div.text().isBlank()
                    && div.children().stream().allMatch(child -> INLINE_TAGS.contains(child.tagName()))) {
                div.tagName("p");
            }
        }
    }

    private static void cleanImages(Element container) {
        for (Element image : new ArrayList<>(container.select("img"))) {
            String src = realImageUrl(image);
            if (src.isBlank() || isNotContentImage(image, src)) {
                image.remove();
            } else {
                image.attr("src", src);
            }
        }
    }

    /** The absolute URL of an image that belongs to the content, or null for placeholders, icons and trackers. */
    static String contentImageUrl(Element image) {
        String src = realImageUrl(image);
        if (src.isBlank() || isNotContentImage(image, src)) {
            return null;
        }
        return absoluteHttp(image, src);
    }

    /** Like {@link #contentImageUrl}, for an author's photo: "avatar" or "author" marks it rather than ruling it out. */
    static String portraitUrl(Element image) {
        String src = realImageUrl(image);
        boolean unusable = src.isBlank() || isTiny(image.attr("width")) || isTiny(image.attr("height"))
                || (TRACKING_IMAGE.matcher(src).find() && !src.contains("gravatar.com/avatar/"))
                || hasToken(image, NOT_A_PORTRAIT_TOKENS);
        return unusable ? null : absoluteHttp(image, src);
    }

    private static String absoluteHttp(Element image, String src) {
        String absolute = StringUtil.resolve(image.baseUri(), src);
        return absolute.startsWith("http://") || absolute.startsWith("https://") ? absolute : null;
    }

    private static String realImageUrl(Element image) {
        for (String attribute : List.of("data-src", "data-lazy-src", "data-original", "data-orig-src")) {
            String value = image.attr(attribute).trim();
            if (!value.isEmpty() && !value.startsWith("data:")) {
                return value;
            }
        }
        String src = image.attr("src").trim();
        if (!src.isEmpty() && !src.startsWith("data:")) {
            return src;
        }
        String fromSet = lastSrcsetUrl(image.attr("data-srcset"));
        if (fromSet.isEmpty()) {
            fromSet = lastSrcsetUrl(image.attr("srcset"));
        }
        if (fromSet.isEmpty() && image.parent() != null && image.parent().tagName().equals("picture")) {
            Element source = image.parent().selectFirst("source[srcset]");
            fromSet = source == null ? "" : lastSrcsetUrl(source.attr("srcset"));
        }
        return fromSet;
    }

    private static String lastSrcsetUrl(String srcset) {
        if (srcset == null || srcset.isBlank()) {
            return "";
        }
        if (srcset.trim().startsWith("data:")) {
            return "";
        }
        String[] candidates = srcset.split(",");
        String last = candidates[candidates.length - 1].trim();
        int space = last.indexOf(' ');
        return space < 0 ? last : last.substring(0, space);
    }

    private static boolean isNotContentImage(Element image, String src) {
        return isTiny(image.attr("width")) || isTiny(image.attr("height"))
                || TRACKING_IMAGE.matcher(src).find()
                || hasToken(image, IMAGE_NOISE_TOKENS);
    }

    private static boolean isTiny(String dimension) {
        try {
            return !dimension.isBlank() && Integer.parseInt(dimension.replaceAll("[^0-9]", "")) < MIN_IMAGE_SIDE;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static void pruneEmpty(Element container) {
        List<Element> all = new ArrayList<>(container.getAllElements());
        for (int i = all.size() - 1; i >= 0; i--) {
            Element element = all.get(i);
            if (element != container
                    && element.parent() != null
                    && PRUNABLE_TAGS.contains(element.tagName())
                    && element.text().isBlank()
                    && element.select("img").isEmpty()) {
                element.remove();
            }
        }
    }
}

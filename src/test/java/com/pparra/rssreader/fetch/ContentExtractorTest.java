package com.pparra.rssreader.fetch;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ContentExtractorTest {

    private final ContentExtractor extractor = new ContentExtractor();

    @Test
    void extractsArticleAndDropsChrome() {
        ExtractedContent content = extractor.extract(Pages.articleHtml("Some long paragraph of text here.", 20), "https://a.com/x");

        assertThat(content.html()).contains("Some long paragraph").doesNotContain("menu").doesNotContain("footer");
        assertThat(content.textLength()).isGreaterThan(500);
        assertThat(content.declaredPaywalled()).isFalse();
    }

    @Test
    void sanitizesScriptsAndEventHandlers() {
        String html = "<html><body><article><p onclick=\"evil()\">Hello " + "x".repeat(300)
                + "</p><script>alert(1)</script><a href=\"javascript:alert(1)\">bad</a></article></body></html>";

        String clean = extractor.extract(html, "https://a.com").html();

        assertThat(clean).doesNotContain("script").doesNotContain("onclick").doesNotContain("javascript:");
    }

    @Test
    void forcesSafeLinkAttributes() {
        String html = "<html><body><article><p>" + "x".repeat(300) + "<a href=\"/rel\">link</a></p></article></body></html>";

        String clean = extractor.extract(html, "https://a.com").html();

        assertThat(clean).contains("href=\"https://a.com/rel\"").contains("noopener");
    }

    @Test
    void detectsDeclaredPaywallInJsonLd() {
        String html = "<html><head><script type=\"application/ld+json\">{\"isAccessibleForFree\": \"False\"}</script></head>"
                + "<body><article><p>" + "x".repeat(300) + "</p></article></body></html>";

        assertThat(extractor.extract(html, "https://a.com").declaredPaywalled()).isTrue();
    }

    @Test
    void detectsPaywallMarkers() {
        String html = "<html><body><article><p>Teaser. Subscribe to continue reading this story. "
                + "x".repeat(250) + "</p></article></body></html>";

        assertThat(extractor.extract(html, "https://a.com").paywallMarkers()).isTrue();
    }

    @Test
    void fallsBackToDenseParagraphContainerWithoutArticleTag() {
        String html = "<html><body><div id=\"menu\"><a>x</a></div><div id=\"story\">"
                + "<p>" + "real story text ".repeat(30) + "</p></div></body></html>";

        assertThat(extractor.extract(html, "https://a.com").html()).contains("real story text");
    }

    private static final String BODY = "This is a genuinely long paragraph of the post written by the author. ".repeat(6);

    private static final String NOISY_POST = """
            <html><head><title>Post</title></head><body>
            <header class="site-header"><a href="/">My Blog</a><a href="/about">About</a></header>
            <div class="layout">
              <article class="post">
                <h1>The Post Title</h1>
                <div class="byline">By Ana Perez <time>2026-01-01</time></div>
                <div class="share-buttons"><a href="https://twitter.com/share">Tweet</a><a href="https://facebook.com/sharer">Facebook</a></div>
                <div class="post-content">
                  <p>%1$s</p>
                  <figure><img src="/img/photo-1.jpg" alt="First photo" width="800" height="600"><figcaption>A caption</figcaption></figure>
                  <p>%1$s</p>
                  <img data-src="/img/lazy-2.jpg" src="data:image/gif;base64,R0lGOD" alt="Lazy photo">
                  <img src="https://stats.example.com/pixel.gif" alt="">
                  <img class="avatar" src="/img/ana.png" alt="Ana">
                  <img src="/img/tiny.png" width="16" height="16" alt="">
                  <p>%1$s</p>
                </div>
                <div class="post-tags">Tags: <a href="/t/a">alpha</a> <a href="/t/b">beta</a></div>
                <div class="author-bio"><img src="/img/ana-big.png" alt="Ana"><p>Ana writes about many things.</p></div>
                <section class="related-posts">
                  <h3>Related articles</h3>
                  <ul><li><a href="/p/1"><img src="/img/rel1.jpg" alt="rel1">Another post worth reading</a></li>
                      <li><a href="/p/2"><img src="/img/rel2.jpg" alt="rel2">Yet another interesting post</a></li></ul>
                </section>
                <form class="newsletter"><input type="email"><button>Subscribe to our newsletter</button></form>
                <section id="comments"><h3>3 comments</h3><p>Great post, thanks!</p></section>
              </article>
              <aside class="sidebar"><h3>Popular</h3><a href="/p/9">Sidebar story</a></aside>
            </div>
            <footer><a href="/privacy">Privacy</a></footer>
            </body></html>""".formatted(BODY);

    private String extractNoisyPost() {
        return extractor.extract(NOISY_POST, "https://blog.com/post").html();
    }

    @Test
    void keepsOnlyTheTextAndImagesOfThePost() {
        String html = extractNoisyPost();

        assertThat(html).contains("genuinely long paragraph").contains("A caption");
        assertThat(html).contains("https://blog.com/img/photo-1.jpg").contains("alt=\"First photo\"");
        assertThat(html).contains("https://blog.com/img/lazy-2.jpg");
    }

    @Test
    void dropsShareBarRelatedPostsNewsletterCommentsBioTagsAndChrome() {
        String html = extractNoisyPost();

        assertThat(html).doesNotContain("Tweet").doesNotContain("Facebook")
                .doesNotContain("Related articles").doesNotContain("Another post worth reading")
                .doesNotContain("rel1.jpg").doesNotContain("Subscribe to our newsletter")
                .doesNotContain("comments").doesNotContain("Great post")
                .doesNotContain("Ana writes").doesNotContain("ana-big.png")
                .doesNotContain("alpha").doesNotContain("Tags:")
                .doesNotContain("Sidebar story").doesNotContain("Privacy").doesNotContain("My Blog")
                .doesNotContain("By Ana Perez");
    }

    @Test
    void dropsTitleHeadingBecauseTheReaderShowsItOnce() {
        assertThat(extractNoisyPost()).doesNotContain("The Post Title").doesNotContain("<h1");
    }

    @Test
    void dropsTrackingPixelsAvatarsAndTinyIcons() {
        String html = extractNoisyPost();

        assertThat(html).doesNotContain("pixel.gif").doesNotContain("ana.png").doesNotContain("tiny.png");
        assertThat(html.split("<img", -1).length - 1).isEqualTo(2);
    }

    @Test
    void outputImagesAreSafeToHotlink() {
        String html = extractNoisyPost();

        assertThat(html).contains("referrerpolicy=\"no-referrer\"").contains("loading=\"lazy\"");
    }

    @Test
    void resolvesLazyImagesFromSrcsetAndPictureSources() {
        String html = "<html><body><article><p>" + BODY + "</p>"
                + "<img src=\"data:image/gif;base64,AAAA\" srcset=\"/small.jpg 400w, /large.jpg 1200w\" alt=\"a\">"
                + "<picture><source srcset=\"/pic-wide.jpg 1x\"><img alt=\"b\"></picture>"
                + "</article></body></html>";

        String clean = extractor.extract(html, "https://blog.com/p").html();

        assertThat(clean).contains("https://blog.com/large.jpg").contains("https://blog.com/pic-wide.jpg");
    }

    @Test
    void cutsEverythingAfterARelatedHeadingEvenWithoutTellTaleClasses() {
        String html = "<html><body><article><p>" + BODY + "</p><p>Closing words of the post.</p>"
                + "<h3>Noticias relacionadas</h3><p>Otro titular</p><p>Y otro titular más</p></article></body></html>";

        String clean = extractor.extract(html, "https://blog.com/p").html();

        assertThat(clean).contains("Closing words").doesNotContain("Noticias relacionadas").doesNotContain("Otro titular");
    }

    @Test
    void removesLinkHeavyBlocksSuchAsRecommendationLists() {
        String html = "<html><body><article><p>" + BODY + "</p>"
                + "<div><a href=\"/a\">Story about one thing</a> <a href=\"/b\">Story about another</a> <a href=\"/c\">Story about a third</a></div>"
                + "</article></body></html>";

        assertThat(extractor.extract(html, "https://blog.com/p").html()).doesNotContain("Story about");
    }

    @Test
    void keepsInlineLinksInsideNormalParagraphs() {
        String html = "<html><body><article><p>" + BODY + " See <a href=\"/ref\">this reference</a> and <a href=\"/ref2\">another one</a>.</p></article></body></html>";

        assertThat(extractor.extract(html, "https://blog.com/p").html()).contains("this reference").contains("another one");
    }

    @Test
    void neverStripsTheWholePostBecauseAWrapperHasANoisyClassName() {
        String html = "<html><body><article class=\"social-article\"><div class=\"comment-able-body\"><p>" + BODY + "</p><p>" + BODY + "</p></div></article></body></html>";

        assertThat(extractor.extract(html, "https://blog.com/p").html()).contains("genuinely long paragraph");
    }

    @Test
    void prefersTheArticleBodyContainerOverTheSurroundingArticleFurniture() {
        String html = "<html><body><article><div class=\"deck\">A standfirst that is not the body</div>"
                + "<div class=\"entry-content\"><p>" + BODY + "</p></div>"
                + "<div class=\"more\">Stuff after the body</div></article></body></html>";

        String clean = extractor.extract(html, "https://blog.com/p").html();

        assertThat(clean).contains("genuinely long paragraph").doesNotContain("standfirst").doesNotContain("Stuff after");
    }

    @Test
    void paywallMarkersInsideRemovedBlocksStillCountAndTextLengthIsMeasuredAfterCleaning() {
        String teaser = "Short teaser of the story that continues behind a wall of payment. ".repeat(3);
        String html = "<html><body><article><p>" + teaser + "</p>"
                + "<div class=\"subscribe-wall\">Subscribe to continue reading this story</div></article></body></html>";

        ExtractedContent content = extractor.extract(html, "https://blog.com/p");

        assertThat(content.paywallMarkers()).isTrue();
        assertThat(content.html()).doesNotContain("Subscribe to continue");
        assertThat(content.textLength()).isLessThan(teaser.length() + 5);
    }

    @Test
    void removesEmptyLeftoverContainers() {
        String clean = extractNoisyPost();

        assertThat(clean).doesNotContain("<div></div>").doesNotContain("<ul></ul>").doesNotContain("<section></section>");
    }

    private static final String SVG_PLACEHOLDER =
            "data:image/svg+xml,%3Csvg%20xmlns%3D%27http%3A%2F%2Fwww.w3.org%2F2000%2Fsvg%27%20width%3D%27529%27%20height%3D%27359%27%3E%3C%2Fsvg%3E";

    @Test
    void resolvesLazyImagesWhoseRealUrlIsInDataOrigSrcBehindASvgPlaceholder() {
        String html = "<html><body><article><p>" + BODY + "</p>"
                + "<img class=\"lazyload alignleft\" src=\"" + SVG_PLACEHOLDER + "\" "
                + "data-orig-src=\"http://blog.com/wp-content/uploads/photo.jpg\" alt=\"Lazy photo\" width=\"529\" height=\"359\">"
                + "</article></body></html>";

        String clean = extractor.extract(html, "https://blog.com/p").html();

        assertThat(clean).contains("http://blog.com/wp-content/uploads/photo.jpg").doesNotContain("data:image");
    }

    @Test
    void aPlaceholderDataUriInSrcsetIsNeverUsedAsTheImageUrl() {
        String html = "<html><body><article><p>" + BODY + "</p>"
                + "<img src=\"" + SVG_PLACEHOLDER + "\" srcset=\"" + SVG_PLACEHOLDER + "\" alt=\"placeholder only\">"
                + "<img src=\"" + SVG_PLACEHOLDER + "\" srcset=\"" + SVG_PLACEHOLDER + "\" "
                + "data-srcset=\"/img/small.jpg 400w, /img/big.jpg 1200w\" alt=\"real\">"
                + "</article></body></html>";

        String clean = extractor.extract(html, "https://blog.com/p").html();

        assertThat(clean).doesNotContain("placeholder only").doesNotContain("%3Csvg").doesNotContain("data:image");
        assertThat(clean).contains("https://blog.com/img/big.jpg");
    }

    private static final String FEATURED_PAGE = "<html><body><header><img src=\"/logo.png\" width=\"300\" height=\"80\" alt=\"Site\"></header>"
            + "<article><div class=\"hero\"><img class=\"attachment-full wp-post-image lazyload\" width=\"1512\" height=\"1030\" "
            + "src=\"data:image/svg+xml,%3Csvg%3E%3C%2Fsvg%3E\" data-orig-src=\"https://blog.com/uploads/featured.jpg\" alt=\"Featured\"></div>"
            + "<div class=\"post-content\"><p>{BODY}</p><p>{BODY}</p></div>"
            + "<section class=\"related-posts\"><img class=\"wp-post-image\" src=\"/uploads/related-thumb.jpg\" width=\"500\" height=\"383\"></section>"
            + "</article></body></html>";

    @Test
    void featuredImageAboveTheBodyIsShownAtTheTopOfTheReaderContent() {
        String clean = extractor.extract(FEATURED_PAGE.replace("{BODY}", BODY), "https://blog.com/p").html();

        assertThat(clean).contains("https://blog.com/uploads/featured.jpg").doesNotContain("data:image");
        assertThat(clean.indexOf("featured.jpg")).isLessThan(clean.indexOf("genuinely long paragraph"));
    }

    @Test
    void siteLogosAndRelatedPostThumbnailsAreNotTreatedAsTheFeaturedImage() {
        String clean = extractor.extract(FEATURED_PAGE.replace("{BODY}", BODY), "https://blog.com/p").html();

        assertThat(clean).doesNotContain("logo.png").doesNotContain("related-thumb.jpg");
    }

    @Test
    void featuredImageIsNotRepeatedWhenTheBodyAlreadyContainsIt() {
        String html = "<html><body><article><img class=\"wp-post-image\" src=\"/f.jpg\" width=\"800\" height=\"500\">"
                + "<div class=\"post-content\"><p>" + BODY + "</p><img src=\"/f.jpg\" width=\"800\" height=\"500\"><p>" + BODY + "</p></div></article></body></html>";

        String clean = extractor.extract(html, "https://blog.com/p").html();

        assertThat(clean.split("f\\.jpg", -1).length - 1).isEqualTo(1);
    }

    @Test
    void pagesWithoutAFeaturedImageStillExtractNormally() {
        String html = "<html><body><article><div class=\"post-content\"><p>" + BODY + "</p></div></article></body></html>";

        assertThat(extractor.extract(html, "https://blog.com/p").html()).doesNotContain("<img").contains("genuinely long paragraph");
    }

    @Test
    void firstImageUrlPicksTheFirstRealContentImage() {
        String html = "<p>x</p><img src=\"https://stats.example.com/pixel.gif\"><img src=\"data:image/gif;base64,AAAA\">"
                + "<img class=\"avatar\" src=\"/a.png\"><img data-orig-src=\"/real.jpg\" src=\"data:image/svg+xml,%3Csvg%3E\" width=\"600\">";

        assertThat(ContentExtractor.firstImageUrl(html, "https://blog.com/p")).isEqualTo("https://blog.com/real.jpg");
    }

    @Test
    void firstImageUrlIsNullWhenThereIsNoUsableImage() {
        assertThat(ContentExtractor.firstImageUrl("<p>text only</p><img src=\"/tiny.png\" width=\"8\">", "https://blog.com/p")).isNull();
        assertThat(ContentExtractor.firstImageUrl(null, "https://blog.com/p")).isNull();
    }

    @Test
    void featuredImageIsFoundEvenWhenPageWrappersOutsideTheArticleHaveNoiseWords() {
        String html = "<html><body class=\"menu-text-align-center has-sidebar\"><div id=\"wrapper\" class=\"side-header social-icons\">"
                + "<article><div class=\"slideshow\"><ul class=\"slides\"><li><a href=\"/big.jpg\"><img class=\"wp-post-image\" "
                + "width=\"1512\" height=\"1030\" src=\"/uploads/hero.jpg\" alt=\"\"></a></li></ul></div>"
                + "<div class=\"post-content\"><p>" + BODY + "</p></div></article></div></body></html>";

        assertThat(extractor.extract(html, "https://blog.com/p").html()).contains("https://blog.com/uploads/hero.jpg");
    }

    @Test
    void featuredImageInsideARelatedPostsBlockInsideTheArticleIsStillIgnored() {
        String html = "<html><body><article><div class=\"related-posts\"><img class=\"wp-post-image\" width=\"500\" height=\"383\" "
                + "src=\"/uploads/rel.jpg\"></div><div class=\"post-content\"><p>" + BODY + "</p></div></article></body></html>";

        assertThat(extractor.extract(html, "https://blog.com/p").html()).doesNotContain("rel.jpg");
    }

    @Test
    void exposesTheMainImageThePageDeclares() {
        String html = "<html><head><meta property=\"og:image\" content=\"/img/main.jpg\"></head><body><article><p>"
                + BODY + "</p></article></body></html>";

        assertThat(extractor.extract(html, "https://blog.com/p").pageImage()).isEqualTo("https://blog.com/img/main.jpg");
    }

    @Test
    void fallsBackToTheTwitterCardImageAndIsNullWithoutAny() {
        String twitter = "<html><head><meta name=\"twitter:image\" content=\"https://cdn.com/t.jpg\"></head><body><article><p>"
                + BODY + "</p></article></body></html>";
        String none = "<html><body><article><p>" + BODY + "</p></article></body></html>";

        assertThat(extractor.extract(twitter, "https://blog.com/p").pageImage()).isEqualTo("https://cdn.com/t.jpg");
        assertThat(extractor.extract(none, "https://blog.com/p").pageImage()).isNull();
    }

    @Test
    void firstImageUrlSkipsAuthorPhotosAndLazyPlaceholders() {
        String html = "<img class=\"journalistInfo__photo\" width=\"74\" src=\"/author.jpg\">"
                + "<img class=\"opening__placeholder\" data-src=\"/tiny.jpg\">"
                + "<img class=\"opening__img\" data-src=\"/post.jpg\">";

        assertThat(ContentExtractor.firstImageUrl(html, "https://blog.com/p")).isEqualTo("https://blog.com/post.jpg");
    }

    private static final String META_BODY = body(0, 12);

    /** Distinct body paragraphs: identical ones would be dropped as repeated text. */
    private static String body(int from, int count) {
        StringBuilder html = new StringBuilder();
        for (int i = from; i < from + count; i++) {
            html.append("<p>Un buen día, hace mucho tiempo (").append(i)
                    .append("), un aborigen australiano lanzó un bumerán con tanta fuerza.</p>");
        }
        return html.toString();
    }

    private static String asides(String html) {
        return org.jsoup.Jsoup.parse(html).select("aside").text();
    }

    @Test
    void wrapsBylineAuthorPhotoDateAndKickerInAsidesWhateverTheClassNames() {
        String html = "<html><body><article><div class=\"x1\"><img alt=\"Rubén Arranz\" src=\"/a.jpg\">"
                + "<h2>Por <div><a href=\"/autores/ruben-arranz-6129/\">Rubén Arranz</a></div></h2></div>"
                + "<div class=\"q\"><div><div>Por <div><a href=\"/autores/ruben-arranz-6129/\">Rubén Arranz</a></div></div>"
                + "<div><span>14/10/2026 - 05:00</span></div></div>"
                + "<div><span>EC EXCLUSIVO</span> <a href=\"/g\"><span>Seguir en Google</span></a></div>"
                + "<div>" + META_BODY + "</div></div></article></body></html>";

        String clean = extractor.extract(html, "https://a.com/x").html();

        assertThat(clean).contains("<aside>");
        String meta = asides(clean);
        assertThat(meta).contains("Rubén Arranz").contains("14/10/2026 - 05:00");
        assertThat(clean).doesNotContain("Seguir en Google").doesNotContain("EC EXCLUSIVO");
        assertThat(meta).doesNotContain("Un buen día");
        assertThat(org.jsoup.Jsoup.parse(clean).select("aside img")).hasSize(1);
        assertThat(clean).contains("Un buen día");
    }

    @Test
    void showsARepeatedBylineOnceKeepingTheOneNextToTheDate() {
        String html = "<html><body><article><div><h2><a href=\"/blog/mala-fama/\">Mala Fama</a></h2>"
                + "<h2>Por <div><a href=\"/autores/alberto-olmos-1137/\">Alberto Olmos</a></div></h2>"
                + "<h2>Su nueva novela ensalza el ocio clásico</h2></div>"
                + "<div><div>Por <div><a href=\"/autores/alberto-olmos-1137/\">Alberto Olmos</a></div></div>"
                + "<div><span>21/12/2026 - 05:00</span></div></div>"
                + "<div>" + META_BODY + "</div></article></body></html>";

        String clean = extractor.extract(html, "https://a.com/x").html();

        assertThat(occurrences(clean, "Alberto Olmos")).isEqualTo(1);
        org.jsoup.nodes.Element kept = org.jsoup.Jsoup.parse(clean).select("aside").stream()
                .filter(a -> a.text().contains("Alberto Olmos")).findFirst().orElseThrow();
        assertThat(kept.text()).contains("21/12/2026 - 05:00");
        assertThat(clean).contains("Mala Fama").contains("Su nueva novela");
    }

    @Test
    void keepsBylinesOfDifferentAuthors() {
        String html = "<html><body><article><p>Por <a href=\"/autores/ana/\">Ana Pérez</a></p>"
                + "<p>Por <a href=\"/autores/luis/\">Luis Gómez</a></p><p>14/10/2026</p>" + META_BODY + "</article></body></html>";

        String clean = extractor.extract(html, "https://a.com/x").html();

        assertThat(clean).contains("Ana Pérez").contains("Luis Gómez");
    }

    @Test
    void recognisesEnglishBylinesAndWordDates() {
        String html = "<html><body><article><p>By Jane Smith</p><p>October 14, 2026</p>" + META_BODY + "</article></body></html>";

        String meta = asides(extractor.extract(html, "https://a.com/x").html());

        assertThat(meta).contains("By Jane Smith").contains("October 14, 2026");
    }

    @Test
    void doesNotMistakeOrdinaryShortParagraphsForMetadata() {
        String html = "<html><body><article><p>Por la tarde llovió mucho en la ciudad</p>"
                + "<p>El 14 de octubre de 2026 el Gobierno anunció una reforma de gran calado para el sector</p>" + META_BODY
                + "</article></body></html>";

        String clean = extractor.extract(html, "https://a.com/x").html();

        assertThat(clean).doesNotContain("<aside>");
    }

    private static final String QUOTE = "Siempre defienden lo público defendiendo exclusivamente lo suyo";
    private static final String SOURCE = "<p>Ahora defienden su sueldo y su solaz. Son tremendos: siempre defienden lo público "
            + "defendiendo exclusivamente lo suyo. Y lo hacen con gran convicción.</p>";
    private static final String FILLER = "<p>" + "Un párrafo corriente del artículo, el primero. ".repeat(6) + "</p>";
    private static final String FILLER_2 = "<p>" + "Otro párrafo corriente, distinto del anterior. ".repeat(6) + "</p>";
    private static final String FIRST = "Es verdad que los profesores de huelga están pidiendo algo justo: ser felices, como todos.";
    private static final String SECOND = "Trabajar poco y ganar mucho es lo que normalmente asociamos con la felicidad completa.";

    private String extractBody(String body) {
        return extractor.extract("<html><body><article>" + body + "</article></body></html>", "https://a.com/x").html();
    }

    private static int occurrences(String text, String needle) {
        return text.split(java.util.regex.Pattern.quote(needle), -1).length - 1;
    }

    @Test
    void dropsAPullQuoteThatRepeatsTheParagraphBeforeIt() {
        String clean = extractBody(FILLER + SOURCE + "<p class=\"bodyObject bodyBlockquote\">" + QUOTE + "</p>" + FILLER_2);

        assertThat(clean).doesNotContain(QUOTE).contains("siempre defienden lo público defendiendo exclusivamente lo suyo");
        assertThat(clean).contains("Y lo hacen con gran convicción.");
    }

    @Test
    void dropsAPullQuotePlacedBeforeItsParagraphAndKeepsTheParagraphInPlace() {
        String clean = extractBody(FILLER + "<p>" + QUOTE + "</p>" + SOURCE + FILLER_2);

        assertThat(clean).doesNotContain(QUOTE);
        assertThat(clean.indexOf("Son tremendos")).isGreaterThan(clean.indexOf("Un párrafo")).isLessThan(clean.indexOf("Otro párrafo"));
    }

    @Test
    void dropsATeaserCopyOfTheOpeningAtTheEndAndKeepsTheOpeningOnTop() {
        String clean = extractBody("<div class=\"news-body-complete\"><p>" + FIRST + "</p><p>" + SECOND + "</p>" + FILLER
                + "</div><div class=\"news-body-summary\"><p>" + FIRST + "</p><p>" + SECOND.substring(0, 60) + "</p></div>");

        assertThat(occurrences(clean, FIRST)).isEqualTo(1);
        assertThat(occurrences(clean, SECOND.substring(0, 60))).isEqualTo(1);
        assertThat(clean.indexOf(FIRST)).isLessThan(clean.indexOf("Un párrafo"));
        assertThat(clean).contains(SECOND);
    }

    @Test
    void betweenExactCopiesWithoutMarkupTheFirstOneStays() {
        String clean = extractBody("<p>" + FIRST + "</p>" + FILLER + "<p>" + FIRST + "</p>");

        assertThat(occurrences(clean, FIRST)).isEqualTo(1);
        assertThat(clean.indexOf(FIRST)).isLessThan(clean.indexOf("Un párrafo"));
    }

    @Test
    void betweenExactCopiesTheOneMarkedAsAQuoteGoesEvenWhenItComesFirst() {
        String clean = extractBody("<blockquote>" + FIRST + "</blockquote>" + FILLER + "<p>" + FIRST + "</p>");

        assertThat(occurrences(clean, FIRST)).isEqualTo(1);
        assertThat(clean).doesNotContain("<blockquote>");
        assertThat(clean.indexOf(FIRST)).isGreaterThan(clean.indexOf("Un párrafo"));
    }

    @Test
    void neverRemovesShortLinesEvenWhenTheyRepeat() {
        String clean = extractBody("<p>Existe, de milagro, un buen profesor.</p>" + FILLER
                + "<p>Existe, de milagro, un buen profesor.</p>");

        assertThat(occurrences(clean, "Existe, de milagro, un buen profesor.")).isEqualTo(2);
    }

    @Test
    void keepsTwoDifferentParagraphsThatShareASentence() {
        String clean = extractBody("<p>Primero lo dijo él. " + FIRST + "</p>" + FILLER + "<p>" + FIRST + " Luego lo repitió ella.</p>");

        assertThat(clean).contains("Primero lo dijo él.").contains("Luego lo repitió ella.");
        assertThat(occurrences(clean, FIRST)).isEqualTo(2);
    }

    @Test
    void matchesWholeWordsOnly() {
        String partial = "he quick brown fox jumps over the lazy dog once again today";
        // Far apart, so only the exact rule applies (nearby, 10 of 11 words in order would count as a reworded copy).
        String clean = extractBody("<p>The quick brown fox jumps over the lazy dog once again today, really.</p>" + FILLER
                + FILLER_2 + "<p>Un tercer párrafo distinto.</p><p>Y un cuarto párrafo.</p><p>" + partial + "</p>");

        assertThat(clean).contains("<p>" + partial + "</p>");
    }

    @Test
    void neverRemovesABlockWithAnImage() {
        String clean = extractBody(SOURCE + FILLER + "<p><img src=\"https://a.com/photo.jpg\" width=\"600\">" + QUOTE + "</p>");

        assertThat(clean).contains("photo.jpg").contains(QUOTE);
    }

    @Test
    void textOnlyDivsBecomeParagraphsSoTheyGetParagraphSpacing() {
        String clean = extractBody("<div><div>Primer párrafo con <a href=\"/x\">un enlace</a> y <strong>negrita</strong>. "
                + "x".repeat(200) + "</div><div>Segundo párrafo.</div></div>");

        org.jsoup.nodes.Element body = org.jsoup.Jsoup.parseBodyFragment(clean).body();
        assertThat(body.select("p").eachText()).hasSize(2).first().asString().startsWith("Primer párrafo con un enlace");
        assertThat(body.select("p a")).hasSize(1);
    }

    @Test
    void wrapperDivsAndImageOnlyDivsStayDivs() {
        String clean = extractBody("<div><p>" + "Texto del artículo. ".repeat(20) + "</p></div>"
                + "<div><img src=\"https://a.com/photo.jpg\" width=\"600\"></div>");

        org.jsoup.nodes.Element body = org.jsoup.Jsoup.parseBodyFragment(clean).body();
        assertThat(body.select("p")).hasSize(1);
        assertThat(body.select("div > img")).hasSize(1);
    }

    @Test
    void repeatedTextIsAlsoFoundInArchiveSnapshotsWhereParagraphsAreDivs() {
        String clean = extractBody("<div><div>" + FIRST + "</div>" + "<div>" + "Texto del artículo. ".repeat(20) + "</div>"
                + "<div>" + FIRST + "</div></div>");

        assertThat(occurrences(clean, FIRST)).isEqualTo(1);
    }

    private static final String TARANTINO = "<p>Pensaba en estas cosas mientras leía la nueva novela de Quentin Tarantino. "
            + "En realidad, sus dos únicas novelas son guiones a los que se ha insuflado levadura literaria, y ambos se "
            + "han convertido en películas.</p>";
    private static final String REWORDED_QUOTE =
            "Las dos únicas novelas de Tarantino son guiones a los que se ha insuflado levadura literaria";

    @Test
    void dropsAPullQuoteTheEditorReworded() {
        String clean = extractBody(FILLER + TARANTINO + "<p>" + REWORDED_QUOTE + "</p>" + FILLER_2);

        assertThat(clean).doesNotContain(REWORDED_QUOTE).contains("sus dos únicas novelas son guiones");
    }

    @Test
    void keepsARewordedSentenceFarFromItsParagraphOrAsAHeading() {
        String far = extractBody(TARANTINO + FILLER + FILLER_2 + "<p>Un tercer párrafo distinto, también largo.</p>"
                + "<p>Y un cuarto párrafo para alejarlo más.</p>" + "<p>" + REWORDED_QUOTE + "</p>");
        String heading = extractBody(FILLER + TARANTINO + "<h2>" + REWORDED_QUOTE + "</h2>" + FILLER_2);

        assertThat(far).contains(REWORDED_QUOTE);
        assertThat(heading).contains(REWORDED_QUOTE);
    }

    @Test
    void keepsAParagraphThatRepeatsTheHeadingAboveIt() {
        String clean = extractBody(FILLER + "<h2>Todo esto para un blog de una sola persona</h2>"
                + "<p>Cuando pasó el susto, me quedó una pregunta dando vueltas.</p>"
                + "<p>Todo esto para un blog de una sola persona.</p>" + FILLER_2);

        assertThat(occurrences(clean, "Todo esto para un blog de una sola persona")).isEqualTo(2);
    }

    @Test
    void keepsANearbySentenceThatSharesOnlySomeOfItsWords() {
        String other = "Las dos novelas de Tarantino no tienen nada que ver con el cine que hizo después";
        String clean = extractBody(FILLER + TARANTINO + "<p>" + other + "</p>" + FILLER_2);

        assertThat(clean).contains(other);
    }

    @Test
    void removesTheSitesPromotionalLinesWhateverTheMarkup() {
        String clean = extractBody("<div><div><div>Prioriza elDiario.es en Google</div></div></div>"
                + "<div><span>EC EXCLUSIVO</span> <a href=\"/g\"><span>Seguir en Google</span></a></div>"
                + FILLER + "<div><a href=\"/err\">He visto un error \u2757\ufe0f</a></div>" + FILLER_2);

        assertThat(clean).doesNotContain("Prioriza").doesNotContain("Seguir en Google").doesNotContain("EC EXCLUSIVO")
                .doesNotContain("He visto un error").contains("el primero").contains("distinto del anterior");
    }

    @Test
    void removesAMembershipCallToActionButKeepsTheRestOfTheSummaryList() {
        String clean = extractBody("<ul><li><h2>El resumen real del artículo, que sí es contenido.</h2></li>"
                + "<li><h2><a href=\"/socios\">'Política para supervivientes' es una carta semanal exclusiva para socios. "
                + "Si tú también lo quieres leer, hazte socio, hazte socia de elDiario.es</a></h2></li></ul>" + FILLER);

        assertThat(clean).contains("El resumen real del artículo").doesNotContain("hazte socio").doesNotContain("/socios");
        assertThat(org.jsoup.Jsoup.parseBodyFragment(clean).select("li")).hasSize(1);
    }

    @Test
    void keepsArticleTextThatMerelyMentionsAPromotionalPhrase() {
        String text = "El ministro pidió a los ciudadanos que se hicieran socios, con un \"hazte socio\" que nadie entendió. "
                + "La campaña de captación, según varias fuentes, costó mucho más de lo previsto y acabó retirada. ".repeat(4);
        String clean = extractBody("<p>" + text + "</p><p>Le dijo: sigue en Google tus noticias, que es lo que hace todo el mundo.</p>"
                + FILLER);

        assertThat(clean).contains("hazte socio").contains("sigue en Google tus noticias");
    }

    @Test
    void cutsTheRecommendationsBlockAfterElRedactorRecomienda() {
        String clean = extractBody(FILLER + FILLER_2 + "<h3>El redactor recomienda</h3><ul><li>Otra noticia</li></ul>");

        assertThat(clean).doesNotContain("El redactor recomienda").doesNotContain("Otra noticia");
    }

    @Test
    void knowsWhenTheContentAlreadyShowsItsAuthor() {
        assertThat(ContentExtractor.hasByline("<aside><a href=\"https://archive.ph/o/x/https://www.eldiario.es/autores/inigo/\">"
                + "Iñigo Sáenz de Ugarte</a> 20 de diciembre de 2026</aside><p>Texto</p>")).isTrue();
        assertThat(ContentExtractor.hasByline("<aside><h2>Por <a href=\"/x\">Alberto Olmos</a></h2></aside>")).isTrue();
        assertThat(ContentExtractor.hasByline("<aside><span>17 de diciembre de 2026</span></aside><p>Texto</p>")).isFalse();
        assertThat(ContentExtractor.hasByline("<p>Por la tarde llovió.</p>")).isFalse();
        assertThat(ContentExtractor.hasByline(null)).isFalse();
    }

    @Test
    void leavesAByLikeLineInTheMiddleOfTheArticleAlone() {
        String html = "<html><body><article>" + body(0, 48) + "<p>Por Juan Pérez</p>" + body(48, 48)
                + "</article></body></html>";

        assertThat(extractor.extract(html, "https://a.com/x").html()).doesNotContain("<aside>");
    }

    private static final String CAPTION_ONLY = "<figure><div><img src=\"data:image/gif;base64,R0\"></div>"
            + "<figcaption>Silvia, en el plató.</figcaption></figure>";

    @Test
    void putsBackAnImageTheSnapshotLostUsingTheOriginalPagesCaption() {
        String original = "<html><body><article>" + FILLER + "<figure><img class=\"lqip__placeholder\" data-src=\"/tiny.jpg\">"
                + "<img src=\"/photo.jpg\"><figcaption> Silvia, en el plató. </figcaption></figure></article></body></html>";
        var images = extractor.extract(original, "https://news.com/a").captionedImages();

        String clean = extractor.extract("<html><body><article>" + FILLER + CAPTION_ONLY + FILLER_2
                + "</article></body></html>", "https://archive.ph/x", "https://news.com/a", images).html();

        assertThat(clean).contains("src=\"https://news.com/photo.jpg\"").contains("<figcaption>");
    }

    @Test
    void usesTheNoscriptImageOfALazyFigure() {
        String clean = extractBody(FILLER + "<figure><img src=\"data:image/gif;base64,R0\"><noscript><img src=\"https://a.com/real.jpg\">"
                + "</noscript><figcaption>Una foto.</figcaption></figure>" + FILLER_2);

        assertThat(clean).contains("https://a.com/real.jpg");
    }

    @Test
    void dropsACaptionWhoseImageCannotBeFound() {
        assertThat(extractBody(FILLER + CAPTION_ONLY + FILLER_2)).doesNotContain("Silvia").doesNotContain("figure");
    }

    @Test
    void keepsACaptionedTableOrCodeSampleWithoutImage() {
        String clean = extractBody(FILLER + "<figure><table><tr><td>tiny</td><td>39M</td></tr></table><figcaption>Modelos.</figcaption></figure>"
                + "<figure><pre>docker ps</pre><figcaption>Comando.</figcaption></figure>" + FILLER_2);

        assertThat(clean).contains("39M").contains("Modelos.").contains("docker ps").contains("Comando.");
    }

    @Test
    void aCropSizeContaining1x1IsNotATrackingPixel() {
        String clean = extractBody(FILLER + "<p><img src=\"https://a.com/56x37:2261x1426/photo.jpg\"></p>"
                + "<p><img src=\"https://a.com/1x1.gif\"></p>" + FILLER_2);

        assertThat(clean).contains("photo.jpg").doesNotContain("1x1.gif");
    }

    @Test
    void dropsWidgetPlaceholders() {
        String clean = extractBody(FILLER + "<div><div>terms.loading</div></div><p>Loading...</p><p>Cargando vídeo…</p>"
                + "<div><span>0:00</span> <span>/</span> <span>0:00</span></div>"
                + "<figure><div>0:00</div><div>0:00</div><div>Speed 2x</div><div>Click and hold to fast-forward</div>"
                + "<div>Video paused</div><div><span>Loading video</span><div>Loading</div></div></figure>" + FILLER_2);

        assertThat(clean).doesNotContain("oading").doesNotContain("Cargando").doesNotContain("0:00").doesNotContain("Speed");
    }

    @Test
    void keepsTextThatOnlyLooksLikeAPlaceholder() {
        String clean = extractBody(FILLER + "<p>Loading the truck took hours.</p><p>compose.yml</p><p>atareao.es</p>"
                + "<p>Pulsa <span>Loading</span> y espera.</p><p>12:30</p><pre>Loading...</pre>"
                + "<div><img src=\"https://a.com/p.jpg\"><span>Loading</span></div>" + FILLER_2);

        assertThat(clean).contains("Loading the truck").contains("compose.yml").contains("atareao.es")
                .contains("<span>Loading</span> y espera").contains("12:30").contains("<pre>Loading...").contains("https://a.com/p.jpg");
    }

    private static final String PHOTO = "<figure><img src=\"https://a.com/lead.jpg\" alt=\"Foto\"><figcaption>%s</figcaption></figure>";

    private static org.jsoup.nodes.Element photoIn(String clean) {
        return org.jsoup.Jsoup.parse(clean).selectFirst("figure:has(img[src=https://a.com/lead.jpg])");
    }

    @Test
    void aCaptionedPhotoInTheAuthorBlockStaysArticleContent() {
        String clean = extractBody("<div><img src=\"https://a.com/ana.jpg\" alt=\"Ana Pérez\"><h2><a href=\"/blog/\">Mi blog</a></h2>"
                + "<h2>Por <a href=\"/autores/ana/\">Ana Pérez</a></h2><div>" + PHOTO.formatted("Dos personas. (EFE)") + "</div></div>"
                + "<div><div>Por <a href=\"/autores/ana/\">Ana Pérez</a></div><span>22/12/2026 - 05:00</span></div>" + FILLER + FILLER_2);

        org.jsoup.nodes.Element photo = photoIn(clean);
        assertThat(photo.closest("aside")).isNull();
        assertThat(photo.text()).isEqualTo("Dos personas. (EFE)");
        var aside = org.jsoup.Jsoup.parse(clean).selectFirst("aside");
        assertThat(aside.text()).isEqualTo("Mi blog");
        assertThat(aside.select("img")).isEmpty();
        assertThat(authorBlock(clean).select("img[alt=Ana Pérez]")).hasSize(1);
        assertThat(occurrences(clean, "/autores/ana/")).isEqualTo(1);
    }

    @Test
    void aDateInACaptionDoesNotMakeThePhotoMetadata() {
        String clean = extractBody("<div>" + PHOTO.formatted("Madrid, 22/12/2026") + "</div>" + FILLER + FILLER_2);

        assertThat(photoIn(clean).closest("aside")).isNull();
        assertThat(clean).doesNotContain("<aside>").contains("Madrid, 22/12/2026");
    }

    @Test
    void savedContentGetsItsPhotoOutOfTheMetadataBlock() {
        String clean = extractor.refresh("<aside><p>Por Ana</p>" + PHOTO.formatted("Uno.") + "</aside><p>Texto</p>",
                "https://a.com/x", java.util.Map.of());

        assertThat(photoIn(clean).previousElementSibling().tagName()).isEqualTo("aside");
    }

    private static final String BOX = "<section><header><span>%s</span></header><div><span></span><ul>"
            + "<li><figure><span>Opinión</span></figure><span><a href=\"%s/uno\">De trampas</a></span> <span>Ignacio Varela</span></li>"
            + "<li><figure><span>Opinión</span></figure><span><a href=\"%s/dos\">El primer día</a></span> <span>Ignacio Varela</span></li>"
            + "</ul></div></section>";

    private String extractWithBox(String title, String linkBase) {
        String html = "<html><body><article>" + FILLER + FILLER_2 + BOX.formatted(title, linkBase, linkBase) + "</article></body></html>";
        return extractor.extract(html, "https://archive.ph/abc", "https://www.news.com/a", java.util.Map.of()).html();
    }

    @Test
    void dropsTheLinksUnderARecommendationsTitleThatHasItsOwnHeader() {
        for (String title : java.util.List.of("El redactor recomienda", "Te puede interesar", "Related articles",
                "Te recomendamos:", "Lo más leído", "Editor’s picks", "Don't miss")) {
            assertThat(extractWithBox(title, "https://archive.ph/o/abc/https://blogs.news.com")).as(title)
                    .doesNotContain("De trampas").doesNotContain("Opinión").doesNotContain(title);
        }
    }

    @Test
    void keepsAnAuthorsListOfRecommendations() {
        for (String title : java.util.List.of("Te recomendamos", "No te pierdas", "Más información", "Recommended")) {
            assertThat(extractWithBox(title, "https://archive.ph/o/abc/https://libros.example")).as(title).contains("De trampas");
        }
        assertThat(extractWithBox("Más información", "https://www.news.com")).as("own references").contains("De trampas");
        assertThat(extractWithBox("Mis libros del año", "https://www.news.com")).contains("De trampas").contains("Mis libros del año");
        assertThat(extractBody(FILLER + "<h2>No te pierdas</h2><ul><li>Rayuela, de Julio Cortázar</li></ul>" + FILLER_2))
                .contains("No te pierdas").contains("Rayuela");
        assertThat(extractBody(FILLER + "<h2>No te pierdas estos discos</h2><ul><li><a href=\"https://a.com/d\">Blue Train</a> de Coltrane, siempre</li></ul>"
                + FILLER_2)).contains("Blue Train");
    }

    private static final String ANA = "<a href=\"/autores/ana/\">Ana Pérez</a>";

    /** The metadata block that names Ana, wherever it is. */
    private static org.jsoup.nodes.Element authorBlock(String clean) {
        return org.jsoup.Jsoup.parse(clean).select("aside").stream()
                .filter(a -> a.text().contains("Ana Pérez")).findFirst().orElseThrow();
    }

    private String page(String content) {
        return extractor.extract("<html><body><main><article>" + content + "</article></main></body></html>", "https://a.com/x").html();
    }

    @Test
    void showsTheAuthorsPhotoBesideTheirNameWhereverThePageHasIt() {
        String byline = "<div>Por " + ANA + "</div><div>22/12/2026 - 05:00</div>";
        java.util.Map<String, String> pages = new java.util.LinkedHashMap<>();
        pages.put("far above the name", "<div><img src=\"/ana.jpg\" alt=\"Ana Pérez\"></div><h2>Un subtítulo largo</h2><div>" + byline + "</div>" + FILLER + FILLER_2);
        pages.put("marked as avatar", "<img class=\"avatar\" src=\"/ana.jpg\" alt=\"Foto de Ana Perez\"><h2>Subtítulo</h2><div>" + byline + "</div>" + FILLER + FILLER_2);
        pages.put("linked to the author page", "<a href=\"/autores/ana/\"><img src=\"/ana.jpg\" alt=\"\"></a><h2>Subtítulo</h2><div>" + byline + "</div>" + FILLER + FILLER_2);
        pages.put("already beside the name", "<div><img src=\"/ana.jpg\" alt=\"\"><span>Por " + ANA + "</span></div>" + FILLER + FILLER_2);
        pages.put("lazy loaded", "<img data-src=\"/ana.jpg\" src=\"data:image/gif;base64,R0\" alt=\"Ana Pérez\"><h2>Subtítulo</h2><div>" + byline + "</div>" + FILLER + FILLER_2);
        pages.put("in a box after the article", "<div>" + byline + "</div>" + FILLER + FILLER_2 + "<div class=\"bio\"><img src=\"/ana.jpg\" alt=\"Ana Pérez\"><p>Periodista.</p></div>");
        pages.put("a name without link", "<img src=\"/ana.jpg\" alt=\"Ana Pérez\"><h2>Subtítulo</h2><p>By Ana Pérez</p>" + FILLER + FILLER_2);
        pages.forEach((name, content) -> {
            String clean = page(content);
            assertThat(authorBlock(clean).child(0).attr("src")).as(name).isEqualTo("https://a.com/ana.jpg");
            assertThat(occurrences(clean, "ana.jpg")).as(name).isEqualTo(1);
        });
    }

    @Test
    void anAuthorWithoutPhotoShowsNone() {
        String clean = page("<div>Por " + ANA + "</div><img src=\"/luis.jpg\" alt=\"Luis Gómez\" class=\"avatar\">" + FILLER + FILLER_2);

        assertThat(clean).doesNotContain("<img");
        assertThat(authorBlock(clean).text()).isEqualTo("Por Ana Pérez");
    }

    @Test
    void eachOfSeveralAuthorsGetsTheirPhoto() {
        String clean = page("<img src=\"/luis.jpg\" alt=\"Luis Gómez\"><img src=\"/ana.jpg\" alt=\"Ana Pérez\"><h2>Subtítulo</h2>"
                + "<p>Por Ana Pérez y Luis Gómez</p>" + FILLER + FILLER_2);

        assertThat(authorBlock(clean).select("> img").eachAttr("alt")).containsExactly("Ana Pérez", "Luis Gómez");
    }

    @Test
    void aPictureOfTheAuthorInsideTheArticleStaysThere() {
        String clean = page("<div>Por " + ANA + "</div>" + FILLER + "<p>" + "Texto del artículo. ".repeat(15) + "</p>"
                + PHOTO.formatted("Ana Pérez, en 2020.") + "<p><img src=\"/big.jpg\" alt=\"Ana Pérez\"></p>" + FILLER_2);

        assertThat(photoIn(clean).closest("aside")).isNull();
        assertThat(org.jsoup.Jsoup.parse(clean).select("p > img[src=https://a.com/big.jpg]")).hasSize(1);
    }

    private static final String SUMMARY = "El último informe anual sobre la realidad de los periodistas advierte del riesgo de una ruptura";

    private org.jsoup.nodes.Element subtitle(String content) {
        return org.jsoup.Jsoup.parse(page(content)).selectFirst("[role=doc-subtitle]");
    }

    @Test
    void aLongHeadingBeforeTheTextIsTheSummary() {
        for (String tag : java.util.List.of("h2", "h3", "h4")) {
            String content = "<" + tag + ">" + SUMMARY + "</" + tag + ">" + PHOTO.formatted("Varios periódicos.") + FILLER + FILLER_2;
            assertThat(subtitle(content).text()).as(tag).isEqualTo(SUMMARY);
            assertThat(page(content)).as(tag).doesNotContain("<" + tag);
        }
    }

    @Test
    void aSummaryBesideTheBylineIsNotSmallPrint() {
        String content = "<div><h2>Mi blog</h2><h2>Por " + ANA + "</h2><h2>" + SUMMARY + "</h2></div>" + FILLER + FILLER_2;

        assertThat(subtitle(content).closest("aside")).isNull();
        assertThat(authorBlock(page(content)).text()).isEqualTo("Mi blog Por Ana Pérez");
    }

    @Test
    void sectionTitlesStayHeadings() {
        assertThat(subtitle("<h2>Algunos datos</h2>" + FILLER + FILLER_2)).isNull();
        assertThat(subtitle(FILLER + "<h2>" + SUMMARY + "</h2>" + FILLER_2)).isNull();
        assertThat(subtitle("<ul><li><h2>" + SUMMARY + "</h2></li></ul>" + FILLER + FILLER_2)).isNull();
    }

    @Test
    void onlyTheFirstLongHeadingIsTheSummary() {
        String clean = page("<h2>" + SUMMARY + "</h2><h2>" + SUMMARY.replace("último", "primer") + " en el sector</h2>" + FILLER + FILLER_2);

        assertThat(org.jsoup.Jsoup.parse(clean).select("[role=doc-subtitle]")).hasSize(1);
        assertThat(org.jsoup.Jsoup.parse(clean).select("h2")).hasSize(1);
    }
}

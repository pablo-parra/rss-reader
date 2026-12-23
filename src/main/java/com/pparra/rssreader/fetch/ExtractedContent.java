package com.pparra.rssreader.fetch;

import java.util.Map;

/**
 * @param pageImage the main image the page declares (og:image / twitter:image), absolute, or null
 * @param captionedImages the page's images by caption, to complete a snapshot that lost them
 */
public record ExtractedContent(
        String html, int textLength, boolean declaredPaywalled, boolean paywallMarkers, String pageImage,
        Map<String, String> captionedImages) {

    public ExtractedContent(String html, int textLength, boolean declaredPaywalled, boolean paywallMarkers) {
        this(html, textLength, declaredPaywalled, paywallMarkers, null, Map.of());
    }
}

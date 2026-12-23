package com.pparra.rssreader.fetch;

import java.util.Map;
import java.util.Optional;

/**
 * @param imageUrl the main image the page declares for the article, or null
 * @param captionedImages the page's images by caption, to complete a snapshot that lost them
 */
public record ContentAttempt(
        Optional<String> html, String failure, String imageUrl, Map<String, String> captionedImages) {

    public static ContentAttempt success(String html) {
        return success(html, null);
    }

    public static ContentAttempt success(String html, String imageUrl) {
        return new ContentAttempt(Optional.of(html), null, imageUrl, Map.of());
    }

    public static ContentAttempt failed(String reason) {
        return failed(reason, null);
    }

    public static ContentAttempt failed(String reason, String imageUrl) {
        return failed(reason, imageUrl, Map.of());
    }

    /** A failed attempt can still know the page's images (a paywalled page declares and shows them). */
    public static ContentAttempt failed(String reason, String imageUrl, Map<String, String> captionedImages) {
        return new ContentAttempt(Optional.empty(), reason, imageUrl, captionedImages);
    }
}

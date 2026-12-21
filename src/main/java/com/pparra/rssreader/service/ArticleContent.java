package com.pparra.rssreader.service;

import com.pparra.rssreader.domain.ContentOrigin;
import com.pparra.rssreader.fetch.ContentExtractor;

public record ArticleContent(String html, ContentOrigin origin, String archiveLookupUrl, String failureReason) {

    /** Whether the content shows its own byline, in which case the reader does not repeat the author under the title. */
    public boolean hasByline() {
        return ContentExtractor.hasByline(html);
    }
}

package com.pparra.rssreader.fetch;

import org.jsoup.nodes.Element;

/**
 * Finds the summary that many sites place between the title and the text and mark up as a heading, and gives it the
 * standard {@code doc-subtitle} role so the reader does not show it as a section title. It is recognised by where it
 * sits (before the first paragraph) and by its length: section titles are short.
 */
final class SummaryMarker {

    static final String ROLE = "doc-subtitle";
    private static final int MIN_SUMMARY_CHARS = 70;
    private static final int MIN_PARAGRAPH_CHARS = 80;

    private SummaryMarker() {
    }

    static void mark(Element container) {
        if (!container.select("[role=" + ROLE + "]").isEmpty()) {
            return;
        }
        for (Element element : container.getAllElements()) {
            boolean insideHeading = element.closest("h2, h3, h4, h5, h6") != null;
            if (element.is("p") && !insideHeading && element.closest("aside, figure, li") == null
                    && element.text().length() >= MIN_PARAGRAPH_CHARS) {
                return; // the article text has started
            }
            if (element.is("h2, h3, h4, h5, h6") && element.closest("li") == null
                    && element.text().length() >= MIN_SUMMARY_CHARS) {
                // A div, because a snapshot's heading may contain paragraphs.
                element.tagName("div").attr("role", ROLE);
                moveOutOfMetadata(element);
                return;
            }
        }
    }

    /** A summary that shares a short block with the byline is content, not small print. */
    private static void moveOutOfMetadata(Element summary) {
        Element aside = summary.closest("aside");
        if (aside != null) {
            aside.after(summary);
            if (aside.text().isBlank() && aside.select("img").isEmpty()) {
                aside.remove();
            }
        }
    }
}

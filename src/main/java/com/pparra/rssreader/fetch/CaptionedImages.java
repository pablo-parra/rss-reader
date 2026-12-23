package com.pparra.rssreader.fetch;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.jsoup.nodes.Element;

/**
 * Repairs figures that lost their image. Lazy-loaded images are often missing from archive.ph snapshots, and media the
 * reader cannot show (video, embeds) is stripped, which leaves a caption that describes nothing. The image is put back
 * when a page is known to show one with the same caption; otherwise the figure goes. A figure with any content besides
 * its caption (a table, a code sample) is left alone.
 */
final class CaptionedImages {

    private static final Pattern NOT_WORD = Pattern.compile("[^\\p{L}\\p{N}]+");

    private CaptionedImages() {
    }

    /** Absolute image URL by normalized caption, for every figure of the page that has both. */
    static Map<String, String> find(Element root) {
        Map<String, String> byCaption = new HashMap<>();
        for (Element figure : root.select("figure:has(figcaption)")) {
            String caption = normalize(figure.select("figcaption").text());
            if (caption.isEmpty()) {
                continue;
            }
            for (Element image : figure.select("img")) {
                String url = ContentExtractor.contentImageUrl(image);
                if (url != null) {
                    byCaption.putIfAbsent(caption, url);
                    break;
                }
            }
        }
        return byCaption;
    }

    /** Restores or removes the figures of {@code container} that consist of a caption only. */
    static void repair(Element container, Map<String, String> imagesByCaption) {
        List<Element> figures = new ArrayList<>(container.select("figure"));
        Collections.reverse(figures); // inner figures of a gallery first
        for (Element figure : figures) {
            String caption = figure.select("figcaption").text();
            if (caption.isBlank() || !figure.select("img").isEmpty()
                    || !normalize(figure.text()).equals(normalize(caption))) {
                continue;
            }
            String url = imagesByCaption.get(normalize(caption));
            if (url == null) {
                figure.remove();
            } else {
                figure.prependChild(new Element("img").attr("src", url).attr("alt", caption));
            }
        }
    }

    private static String normalize(String text) {
        return NOT_WORD.matcher(text.toLowerCase(Locale.ROOT)).replaceAll(" ").trim();
    }
}

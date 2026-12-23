package com.pparra.rssreader.fetch;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;

/**
 * Shows an author's photo next to their name. The two are matched by who they name, wherever each one sits on the
 * page, so it does not depend on a site's structure: a photo belongs to an author when its description is their name
 * ("Ana Pérez", "Foto de Ana Pérez"), when it links to the same author page as their name, or when it shares a block
 * with nothing but their byline. An author without a photo simply has none.
 */
final class AuthorPhotos {

    private static final String CAPTIONED = "figure:has(figcaption)";
    /** A paragraph this long means the article text has started; later images are article content. */
    private static final int ARTICLE_PARAGRAPH_CHARS = 200;
    /** Words around the name in a photo's description. */
    private static final Set<String> DESCRIPTION_WORDS = Set.of(
            "foto", "fotografia", "imagen", "retrato", "avatar", "perfil", "autor", "autora", "del", "la", "el", "de",
            "photo", "picture", "image", "portrait", "headshot", "profile", "author", "of", "by", "s");

    private AuthorPhotos() {
    }

    /** Absolute photo URL by normalized name. Called on the whole page, before clean-up drops images marked "avatar". */
    static Map<String, String> find(Element root) {
        Map<String, String> nameByAuthorPage = new HashMap<>();
        for (Element link : root.select("a[href]")) {
            if (MetadataMarker.isAuthorLink(link) && !link.text().isBlank()) {
                nameByAuthorPage.putIfAbsent(link.absUrl("href"), normalize(link.text()));
            }
        }
        Map<String, String> photos = new HashMap<>();
        for (Element image : root.select("img")) {
            String name = nameOf(image, nameByAuthorPage);
            String url = name.isEmpty() || image.closest(CAPTIONED) != null ? null : ContentExtractor.portraitUrl(image);
            if (url != null) {
                photos.putIfAbsent(name, url);
            }
        }
        return photos;
    }

    private static String nameOf(Element image, Map<String, String> nameByAuthorPage) {
        String described = describedName(image);
        if (!described.isEmpty()) {
            return described;
        }
        Element link = image.closest("a[href]");
        if (link != null && nameByAuthorPage.containsKey(link.absUrl("href"))) {
            return nameByAuthorPage.get(link.absUrl("href"));
        }
        Element block = image.parent();
        while (block != null && block.text().isBlank()) {
            block = block.parent();
        }
        if (block == null || block.select("img").size() > 1 || !MetadataMarker.isBylineOnly(block)) {
            return "";
        }
        List<String> names = MetadataMarker.authorNames(block);
        return names.size() == 1 ? normalize(names.get(0)) : "";
    }

    private static String describedName(Element image) {
        List<String> words = new ArrayList<>(List.of(normalize(image.attr("alt")).split(" ")));
        while (!words.isEmpty() && DESCRIPTION_WORDS.contains(words.get(0))) {
            words.remove(0);
        }
        while (!words.isEmpty() && DESCRIPTION_WORDS.contains(words.get(words.size() - 1))) {
            words.remove(words.size() - 1);
        }
        return String.join(" ", words);
    }

    /** Puts each author's photo at the start of the metadata block that names them, beside the rest of the block. */
    static void place(Element container, Map<String, String> photosByName) {
        Map<String, Element> blockByName = new LinkedHashMap<>();
        for (Element aside : container.select("aside")) {
            for (String author : MetadataMarker.authorNames(aside)) {
                blockByName.merge(normalize(author), aside,
                        (first, next) -> !MetadataMarker.hasDate(first) && MetadataMarker.hasDate(next) ? next : first);
            }
        }
        Map<Element, List<Element>> photosByBlock = new LinkedHashMap<>();
        blockByName.forEach((name, aside) -> {
            String url = photosByName.get(name);
            if (url != null) {
                removeCopies(container, name, url);
                photosByBlock.computeIfAbsent(aside, key -> new ArrayList<>())
                        .add(new Element("img").attr("src", url).attr("alt", displayName(aside, name)));
            }
        });
        photosByBlock.forEach((aside, photos) -> {
            List<Node> rest = new ArrayList<>(aside.childNodes());
            boolean wrapped = aside.childrenSize() == 1 && aside.child(0).tagName().equals("div") && aside.ownText().isBlank();
            if (!wrapped) {
                Element text = new Element("div");
                rest.forEach(Node::remove);
                text.appendChildren(rest);
                aside.appendChild(text);
            }
            aside.prependChildren(photos);
        });
    }

    private static String displayName(Element aside, String name) {
        return MetadataMarker.authorNames(aside).stream().filter(n -> normalize(n).equals(name)).findFirst().orElse("");
    }

    /** Removes the author's photo from where the page had it, but never an image from the middle of the article. */
    private static void removeCopies(Element container, String name, String url) {
        boolean articleStarted = false;
        for (Element element : new ArrayList<>(container.getAllElements())) {
            if (element.tagName().equals("p") && element.text().length() >= ARTICLE_PARAGRAPH_CHARS) {
                articleStarted = true;
            }
            if (!element.tagName().equals("img") || element.closest(CAPTIONED) != null
                    || (articleStarted && element.closest("aside") == null)
                    || !(describedName(element).equals(name) || url.equals(element.absUrl("src")))) {
                continue;
            }
            Element parent = element.parent();
            element.remove();
            while (parent != null && parent != container && parent.text().isBlank() && parent.select("img").isEmpty()) {
                Element empty = parent;
                parent = parent.parent();
                empty.remove();
            }
        }
    }

    static String normalize(String text) {
        String plain = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return plain.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }
}

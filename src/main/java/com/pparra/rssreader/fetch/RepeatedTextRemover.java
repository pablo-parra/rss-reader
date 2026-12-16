package com.pparra.rssreader.fetch;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.jsoup.nodes.Element;

/**
 * Removes text blocks that only repeat text the article already has: pull quotes ("highlights" set in bigger type
 * next to the paragraph they come from) and teaser copies of the body that some pages render twice.
 *
 * <p>A block is removed only when its whole text (case, punctuation and spacing ignored) is contained in another
 * block that stays, so no words are ever lost. The block that stays is the longer one, which is the real paragraph in
 * its original place; between exact copies, one marked up as a quote or teaser goes first, otherwise the earlier one
 * stays. Blocks under {@link #MIN_CHARS} characters and blocks with images are never touched.
 */
final class RepeatedTextRemover {

    static final int MIN_CHARS = 40;

    private static final String BLOCKS = "p, blockquote, li, h2, h3, h4, h5, h6";
    private static final Pattern NOT_WORD = Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final Set<String> HIGHLIGHT_TOKENS =
            Set.of("blockquote", "pullquote", "quote", "highlight", "destacado", "destacat", "cita", "summary", "teaser");

    private RepeatedTextRemover() {
    }

    /** Removes the repeated blocks from {@code container} and returns their text, in document order. */
    static List<String> remove(Element container) {
        List<Block> blocks = new ArrayList<>();
        for (Element element : container.select(BLOCKS)) {
            if (element != container && element.select(BLOCKS).size() == 1) { // leaf blocks only; select includes itself
                blocks.add(new Block(element, blocks.size(), normalize(element.text()), isHighlight(element, container)));
            }
        }

        // Decide the blocks that are most likely the real text first: longer, then not marked as a highlight, then
        // earlier. A block goes only if it is contained in one that was already kept.
        List<Block> byPriority = new ArrayList<>(blocks);
        byPriority.sort(Comparator.comparingInt((Block b) -> -b.text().length())
                .thenComparing(Block::highlight)
                .thenComparingInt(Block::index));

        List<Block> kept = new ArrayList<>();
        List<Block> doomed = new ArrayList<>();
        for (Block block : byPriority) {
            boolean repeated = block.text().length() >= MIN_CHARS
                    && block.element().select("img").isEmpty()
                    && kept.stream().anyMatch(other -> other.contains(block));
            (repeated ? doomed : kept).add(block);
        }

        doomed.sort(Comparator.comparingInt(Block::index));
        List<String> removed = new ArrayList<>();
        for (Block block : doomed) {
            removed.add(block.element().text());
            block.element().remove();
        }
        return removed;
    }

    private static String normalize(String text) {
        return NOT_WORD.matcher(text.toLowerCase(Locale.ROOT)).replaceAll(" ").trim();
    }

    private static boolean isHighlight(Element element, Element container) {
        for (Element current = element; current != null && current != container; current = current.parent()) {
            if (current.tagName().equals("blockquote") || hasHighlightToken(current)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasHighlightToken(Element element) {
        String attributes = element.className() + " " + element.id();
        String spaced = attributes.replaceAll("([a-z0-9])([A-Z])", "$1 $2").toLowerCase(Locale.ROOT);
        for (String token : spaced.split("[^a-z0-9]+")) {
            if (HIGHLIGHT_TOKENS.contains(token)) {
                return true;
            }
        }
        return false;
    }

    private record Block(Element element, int index, String text, boolean highlight) {

        /** Whole-word containment, so "art" never matches inside "party". */
        boolean contains(Block other) {
            return (" " + text + " ").contains(" " + other.text() + " ");
        }
    }
}

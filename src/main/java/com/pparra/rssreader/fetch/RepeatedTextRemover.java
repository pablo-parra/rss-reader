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
 *
 * <p>Editors often reword a pull quote slightly ("sus dos únicas novelas son…" becomes "Las dos únicas novelas de
 * Tarantino son…"). So a short block (at least {@link #MIN_NEAR_WORDS} words, not a heading) also goes when at least
 * {@link #NEAR_SHARE} of its words appear, in the same order, in a longer block that stays within
 * {@link #NEAR_DISTANCE} blocks of it. The few words that differ are the editor's rewording, not article text.
 *
 * <p>Only paragraphs, quotes and list items count as the copy that stays: a paragraph that repeats a heading is kept.
 */
final class RepeatedTextRemover {

    static final int MIN_CHARS = 40;
    static final int MIN_NEAR_WORDS = 8;
    static final int MAX_NEAR_WORDS = 60;
    static final double NEAR_SHARE = 0.8;
    static final int NEAR_DISTANCE = 3;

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
                    && kept.stream().filter(other -> !other.isHeading())
                            .anyMatch(other -> other.contains(block) || other.nearlyContains(block));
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

        /** A heading never stands in for article text: a paragraph that repeats one is kept (the author's choice). */
        boolean isHeading() {
            return element.tagName().matches("h[2-6]");
        }

        /** A reworded copy of a short, nearby block: most of its words, in order (see the class comment). */
        boolean nearlyContains(Block other) {
            if (Math.abs(index - other.index()) > NEAR_DISTANCE || other.isHeading()) {
                return false;
            }
            String[] mine = text.split(" ");
            String[] theirs = other.text().split(" ");
            if (theirs.length < MIN_NEAR_WORDS || theirs.length > MAX_NEAR_WORDS || mine.length <= theirs.length) {
                return false;
            }
            return commonInOrder(theirs, mine) >= NEAR_SHARE * theirs.length;
        }

        /** Length of the longest common subsequence of two word lists. */
        private static int commonInOrder(String[] a, String[] b) {
            int[] previous = new int[b.length + 1];
            for (String word : a) {
                int[] current = new int[b.length + 1];
                for (int j = 0; j < b.length; j++) {
                    current[j + 1] = word.equals(b[j]) ? previous[j] + 1 : Math.max(previous[j + 1], current[j]);
                }
                previous = current;
            }
            return previous[b.length];
        }

        /** Whole-word containment, so "art" never matches inside "party". */
        boolean contains(Block other) {
            return (" " + text + " ").contains(" " + other.text() + " ");
        }
    }
}

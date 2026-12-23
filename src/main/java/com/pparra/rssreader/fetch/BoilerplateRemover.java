package com.pparra.rssreader.fetch;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.jsoup.nodes.Element;

/**
 * Removes the site's own promotional lines that end up inside the article text: "add us to Google" buttons, "report
 * an error" links, "exclusive" labels, membership calls to action, and the text that widgets show before their script
 * runs ("Loading...", an untranslated "terms.loading" key, a player's "0:00 / 0:00"). archive.ph snapshots strip class names, so the
 * lines are recognised by what they say. A line goes only when it is the whole text of its element (or, for a call to
 * action, a short block around it), so an article that merely mentions one of these phrases keeps its text.
 */
final class BoilerplateRemover {

    /** Calls to action are short; a longer block containing the phrase is article text. */
    private static final int MAX_CTA_CHARS = 400;

    private static final Pattern NOT_WORD = Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final List<Pattern> WHOLE_TEXT = List.of(
            // "Prioriza elDiario.es en Google", "Seguir en Google", "Síguenos en Google", "Añádenos a Google"...
            Pattern.compile("^(prioriza|priorizar|seguir|síguenos|siguenos|sigue|añádenos|anadenos|añade|anade|follow)"
                    + "( [\\p{L}\\p{N} ]{1,30})? (en|a|on) google$"),
            Pattern.compile("^he visto un error$"),
            Pattern.compile("^ec exclusivo$"));
    private static final List<String> CALLS_TO_ACTION = List.of("hazte socio", "hazte socia", "hazte suscriptor");
    /** "Loading...", "Cargando vídeo" or a translation key such as "terms.loading", as the whole text of a block. */
    private static final Pattern LOADING = Pattern.compile(
            "(?iu)^(?:[\\w-]+[._])*(?:loading|cargando|carregando|chargement)"
                    + "(?: (?:video|vídeo|audio|player|content|contenido|comments|comentarios))?\\s*[.…]*$");
    /** Controls of an audio or video player that never started, normalized. */
    private static final Pattern IDLE_PLAYER = Pattern.compile(
            "^(?:(?:0 00 0 00|speed \\d+(?: \\d+)?x|click and hold to fast forward|video paused|loading video|loading)(?: |$))+$");
    private static final String PLACEHOLDER_BLOCKS = "p, div, section, figure";
    private static final String BLOCKS = "p, li, div, h2, h3, h4, h5, h6, blockquote";

    private BoilerplateRemover() {
    }

    /** Removes the promotional lines from {@code container} and returns their text, in document order. */
    static List<String> remove(Element container) {
        List<Element> doomed = new ArrayList<>();
        for (Element element : container.getAllElements()) {
            if (element == container || doomed.stream().anyMatch(d -> isInside(element, d))) {
                continue;
            }
            String text = normalize(element.text());
            boolean promo = WHOLE_TEXT.stream().anyMatch(p -> p.matcher(text).matches())
                    || isWidgetPlaceholder(element, text)
                    || isInnermostBlockWithCallToAction(element, text);
            if (promo) {
                doomed.add(element);
            }
        }
        List<String> removed = new ArrayList<>();
        for (Element element : doomed) {
            removed.add(element.text());
            element.remove();
        }
        return removed;
    }

    private static boolean isWidgetPlaceholder(Element element, String text) {
        return element.is(PLACEHOLDER_BLOCKS) && element.select("img").isEmpty()
                && (LOADING.matcher(element.text().trim()).matches() || IDLE_PLAYER.matcher(text).matches());
    }

    private static boolean isInnermostBlockWithCallToAction(Element element, String text) {
        if (!element.is(BLOCKS) || element.text().length() > MAX_CTA_CHARS
                || CALLS_TO_ACTION.stream().noneMatch(text::contains)) {
            return false;
        }
        return element.select(BLOCKS).stream()
                .filter(inner -> inner != element)
                .noneMatch(inner -> CALLS_TO_ACTION.stream().anyMatch(normalize(inner.text())::contains));
    }

    private static boolean isInside(Element inner, Element outer) {
        for (Element p = inner.parent(); p != null; p = p.parent()) {
            if (p == outer) {
                return true;
            }
        }
        return false;
    }

    private static String normalize(String text) {
        return NOT_WORD.matcher(text.toLowerCase(Locale.ROOT)).replaceAll(" ").trim();
    }
}

package com.kursova.fishingknowledge.web;

import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class MarkdownRenderService {

    private static final Pattern MARKDOWN_MEDIA = Pattern.compile("(!)?\\[([^\\]]+)]\\(((?:https?://|/uploads/)[^\\s)]+)\\)");

    public String render(String markdown) {
        if (markdown == null || markdown.isBlank()) {
            return "";
        }

        StringBuilder html = new StringBuilder();
        Matcher matcher = MARKDOWN_MEDIA.matcher(markdown);
        int cursor = 0;
        while (matcher.find()) {
            html.append(renderPlainText(markdown.substring(cursor, matcher.start())));
            if ("!".equals(matcher.group(1))) {
                html.append(renderImage(matcher.group(2), matcher.group(3)));
            } else {
                html.append(renderLink(matcher.group(2), matcher.group(3)));
            }
            cursor = matcher.end();
        }
        html.append(renderPlainText(markdown.substring(cursor)));
        return html.toString();
    }

    private String renderPlainText(String text) {
        return HtmlUtils.htmlEscape(text)
                .replace("\r\n", "\n")
                .replace("\n", "<br>");
    }

    private String renderLink(String label, String url) {
        String safeLabel = HtmlUtils.htmlEscape(label);
        String safeUrl = HtmlUtils.htmlEscape(url);
        return """
                <a href="%s" target="_blank" rel="noopener noreferrer" class="inline-flex rounded-full border border-cyan-300/30 bg-cyan-300/10 px-2 py-1 text-cyan-100 underline decoration-cyan-300/40 underline-offset-4 hover:bg-cyan-300/20">%s</a>
                """.formatted(safeUrl, safeLabel).strip();
    }

    private String renderImage(String alt, String url) {
        String safeAlt = HtmlUtils.htmlEscape(alt);
        String safeUrl = HtmlUtils.htmlEscape(url);
        return """
                <figure class="my-4 overflow-hidden rounded-2xl border border-white/10 bg-white/5">
                    <img src="%s" alt="%s" loading="lazy" class="max-h-80 w-full object-contain bg-white p-3">
                    <figcaption class="px-4 py-2 text-sm text-slate-400">%s</figcaption>
                </figure>
                """.formatted(safeUrl, safeAlt, safeAlt).strip();
    }
}

package com.example.LibraryManagement.librarymanagement.util;

import org.springframework.web.util.HtmlUtils;

/**
 * Links to the web app (library.frontend-url / FRONTEND_URL) for emails and SMS, so a student can tap
 * straight into the right page. Every method returns an empty string when no frontend URL is set,
 * so messages simply go out without a link.
 */
public final class AppLink {

    public static final String LOGIN = "/login";
    public static final String MY_BOOKS = "/my-books";
    public static final String DUES = "/dues";

    private AppLink() {
    }

    /** "https://app.example" + "/my-books", ignoring a trailing slash on the base; "" when no base is set. */
    public static String url(String baseUrl, String path) {
        if (baseUrl == null || baseUrl.isBlank()) {
            return "";
        }
        return baseUrl.trim().replaceAll("/+$", "") + path;
    }

    /** SMS text with " Open the app: <link>" added at the end, or the text unchanged when no base is set. */
    public static String sms(String text, String baseUrl, String path) {
        String link = url(baseUrl, path);
        return link.isEmpty() ? text : text + " Open the app: " + link;
    }

    /** A button-style link for HTML emails, or "" when no base is set. */
    public static String emailButton(String baseUrl, String path, String label) {
        String link = url(baseUrl, path);
        if (link.isEmpty()) {
            return "";
        }
        String href = HtmlUtils.htmlEscape(link);
        return """
                <p style="text-align:center; margin:24px 0;">
                  <a href="%s" style="background:#0b66d1; color:#ffffff; text-decoration:none; padding:12px 22px;
                     border-radius:6px; font-weight:bold; display:inline-block;">%s</a>
                </p>
                <p style="color:#6b7280; font-size:12px; text-align:center;">Or open this link: <a href="%s">%s</a></p>
                """.formatted(href, HtmlUtils.htmlEscape(label), href, href);
    }
}

package com.example.LibraryManagement.librarymanagement.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AppLinkTest {

    @Test
    void joinsBaseAndPathIgnoringTrailingSlashes() {
        assertThat(AppLink.url("https://app.test/", AppLink.MY_BOOKS)).isEqualTo("https://app.test/my-books");
        assertThat(AppLink.url(" https://app.test ", AppLink.LOGIN)).isEqualTo("https://app.test/login");
    }

    @Test
    void noBaseMeansNoLink() {
        assertThat(AppLink.url("", AppLink.LOGIN)).isEmpty();
        assertThat(AppLink.url(null, AppLink.LOGIN)).isEmpty();
        assertThat(AppLink.sms("Hello.", " ", AppLink.LOGIN)).isEqualTo("Hello.");
        assertThat(AppLink.emailButton(null, AppLink.DUES, "See my dues")).isEmpty();
    }

    @Test
    void smsEndsWithTheLink() {
        assertThat(AppLink.sms("Hello.", "https://app.test", AppLink.DUES))
                .isEqualTo("Hello. Open the app: https://app.test/dues");
    }

    @Test
    void emailButtonLinksToThePageAndEscapesTheLabel() {
        assertThat(AppLink.emailButton("https://app.test", AppLink.MY_BOOKS, "Books & fines"))
                .contains("href=\"https://app.test/my-books\"", "Books &amp; fines");
    }
}

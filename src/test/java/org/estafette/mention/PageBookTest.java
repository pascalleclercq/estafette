package org.estafette.mention;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class PageBookTest {

    @Test
    void facebookAddressesAreNormalized() {
        assertThat(PageBook.normalizeUrl("facebook.com/MairieDeLille")).isEqualTo("https://www.facebook.com/MairieDeLille");
        assertThat(PageBook.normalizeUrl(" https://m.facebook.com/MonAssociation/?ref=bookmarks ")).isEqualTo("https://www.facebook.com/MonAssociation");
        assertThat(PageBook.normalizeUrl("https://www.facebook.com/profile.php?id=100064512345678"))
            .isEqualTo("https://www.facebook.com/profile.php?id=100064512345678");
        assertThat(PageBook.normalizeUrl("")).isNull();
    }

    @Test
    void otherAddressesAreRefused() {
        for (String url : new String[] {"https://evil.example/facebook.com", "javascript:alert(1)", "https://www.facebook.com/",
                "https://facebook.com.evil.example/x"}) {
            assertThatThrownBy(() -> PageBook.normalizeUrl(url)).as(url).isInstanceOf(ResponseStatusException.class);
        }
    }
}

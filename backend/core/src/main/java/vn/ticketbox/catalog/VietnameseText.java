package vn.ticketbox.catalog;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

final class VietnameseText {
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");

    private VietnameseText() {}

    static String normalize(String text) {
        return MARKS.matcher(
                        Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD))
                .replaceAll("")
                .replace('đ', 'd');
    }
}

/*
 * SPDX-FileCopyrightText: 2026 Project Matrixx
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.clipboard;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Removes the parameters from links that only tell a site who shared them and where. */
final class LinkCleaner {
    private static final int MAX_LENGTH = 100_000;

    // Punctuation at the end belongs to the sentence around the link.
    private static final Pattern LINK = Pattern.compile(
            "https?://[^\\s<>\"']*[^\\s<>\"'.,;:!?)\\]}]", Pattern.CASE_INSENSITIVE);

    private static final Set<String> TRACKERS = Set.of(
            "fbclid", "gclid", "gclsrc", "dclid", "gbraid", "wbraid", "srsltid", "msclkid",
            "yclid", "ysclid", "_openstat", "igsh", "igshid", "twclid", "ttclid", "li_fat_id",
            "mc_cid", "mc_eid", "mkt_tok", "_hsenc", "_hsmi", "oly_anon_id", "oly_enc_id",
            "vero_id", "wickedid");

    private LinkCleaner() {}

    /** Returns {@code text} itself if there is nothing to remove. */
    static String clean(String text) {
        if (text.length() > MAX_LENGTH || text.indexOf('?') < 0) return text;
        final Matcher matcher = LINK.matcher(text);
        final StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            matcher.appendReplacement(result, Matcher.quoteReplacement(cleanLink(matcher.group())));
        }
        matcher.appendTail(result);
        final String cleaned = result.toString();
        return cleaned.equals(text) ? text : cleaned;
    }

    private static String cleanLink(String link) {
        final int fragmentStart = link.indexOf('#');
        final String fragment = fragmentStart < 0 ? "" : link.substring(fragmentStart);
        final String address = fragmentStart < 0 ? link : link.substring(0, fragmentStart);
        final int queryStart = address.indexOf('?');
        if (queryStart < 0) return link;

        final boolean shareId = usesShareId(address.substring(0, queryStart));
        final StringBuilder query = new StringBuilder();
        for (String parameter : address.substring(queryStart + 1).split("&", -1)) {
            final int end = parameter.indexOf('=');
            final String name = (end < 0 ? parameter : parameter.substring(0, end))
                    .toLowerCase(Locale.ROOT);
            if (name.startsWith("utm_") || TRACKERS.contains(name)
                    || (shareId && name.equals("si"))) {
                continue;
            }
            query.append(query.length() == 0 ? '?' : '&').append(parameter);
        }
        return address.substring(0, queryStart) + query + fragment;
    }

    /** These sites name the person who shared the link in "si", others may need it. */
    private static boolean usesShareId(String address) {
        final String host = address.substring(address.indexOf("//") + 2).split("/", 2)[0]
                .toLowerCase(Locale.ROOT);
        return host.equals("youtu.be") || host.equals("youtube.com")
                || host.endsWith(".youtube.com") || host.equals("open.spotify.com");
    }
}

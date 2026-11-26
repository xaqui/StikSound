package app.stiksound.android;

import java.net.URI;
import java.util.Locale;

final class YoutubeLink {
    private YoutubeLink() {}

    static String canonicalize(String value) {
        if (value == null || value.length() > 2048) throw new IllegalArgumentException("Invalid link");
        URI uri = URI.create(value.trim());
        String host = uri.getHost();
        if (host == null || !("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                || uri.getPort() != -1 || uri.getRawUserInfo() != null) {
            throw new IllegalArgumentException("Invalid link");
        }
        host = host.toLowerCase(Locale.ROOT);
        switch (host) {
            case "youtube.com", "www.youtube.com", "m.youtube.com", "youtu.be" -> {}
            default -> throw new IllegalArgumentException("Invalid link");
        }

        String path = uri.getRawPath();
        String id;
        if ("youtu.be".equals(host)) {
            id = path.startsWith("/") ? path.substring(1) : "";
        } else if (path.startsWith("/shorts/")) {
            id = path.substring("/shorts/".length());
        } else if (path.equals("/watch") && uri.getRawQuery() != null) {
            id = null;
            for (String pair : uri.getRawQuery().split("&")) {
                if (!pair.startsWith("v=")) continue;
                if (id != null) throw new IllegalArgumentException("Ambiguous video ID");
                id = pair.substring(2);
            }
        } else {
            throw new IllegalArgumentException("Invalid link");
        }
        if (id == null || !id.matches("[A-Za-z0-9_-]{11}")) throw new IllegalArgumentException("Invalid video ID");
        return "https://www.youtube.com/watch?v=" + id;
    }
}

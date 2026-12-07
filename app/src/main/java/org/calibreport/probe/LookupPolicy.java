package org.calibreport.probe;

import java.net.URI;
import java.util.Locale;

/** Shared URL policy for the remote viewer; no app-local or privileged schemes. */
final class LookupPolicy {
    private LookupPolicy() {}
    static boolean allowed(String raw, boolean httpsOnly) {
        if (raw == null || raw.length() > 12000 || raw.indexOf('\\') >= 0) return false;
        try {
            URI uri = new URI(raw);
            String scheme = uri.getScheme(), host = uri.getHost();
            if (scheme == null || host == null || uri.getRawUserInfo() != null) return false;
            if (!scheme.equalsIgnoreCase("https") && (httpsOnly || !scheme.equalsIgnoreCase("http"))) return false;
            host = host.toLowerCase(Locale.ROOT);
            while (host.endsWith(".")) host = host.substring(0, host.length()-1);
            return !host.isEmpty() && !host.equals("appassets.androidplatform.net") && !host.endsWith(".appassets.androidplatform.net");
        } catch (Exception e) { return false; }
    }
}

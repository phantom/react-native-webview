package com.reactnativecommunity.webview;

import android.webkit.PermissionRequest;

import androidx.annotation.Nullable;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;

final class RNCMediaCapturePermission {
    enum Decision {
        PROMPT,
        GRANT,
        DENY
    }

    private static final String GRANT_TYPE_DENY = "deny";
    private static final String GRANT_TYPE_GRANT = "grant";
    private static final String GRANT_TYPE_GRANT_IF_SAME_HOST_ELSE_PROMPT = "grantIfSameHostElsePrompt";
    private static final String GRANT_TYPE_GRANT_IF_SAME_HOST_ELSE_DENY = "grantIfSameHostElseDeny";

    private RNCMediaCapturePermission() {}

    static Decision resolveDecision(
        @Nullable String grantType,
        @Nullable String requestHost,
        @Nullable String currentHost
    ) {
        if (GRANT_TYPE_DENY.equals(grantType)) {
            return Decision.DENY;
        }
        if (GRANT_TYPE_GRANT.equals(grantType)) {
            return Decision.GRANT;
        }
        if (GRANT_TYPE_GRANT_IF_SAME_HOST_ELSE_PROMPT.equals(grantType)) {
            return isSameHost(requestHost, currentHost) ? Decision.GRANT : Decision.PROMPT;
        }
        if (GRANT_TYPE_GRANT_IF_SAME_HOST_ELSE_DENY.equals(grantType)) {
            return isSameHost(requestHost, currentHost) ? Decision.GRANT : Decision.DENY;
        }
        return Decision.PROMPT;
    }

    static String[] filterRequestedResources(Decision decision, String[] resources) {
        if (decision != Decision.DENY) {
            return resources;
        }

        List<String> filteredResources = new ArrayList<>(resources.length);
        for (String resource : resources) {
            if (!isMediaCaptureResource(resource)) {
                filteredResources.add(resource);
            }
        }
        return filteredResources.toArray(new String[0]);
    }

    static @Nullable String extractHost(@Nullable String url) {
        if (url == null || url.isEmpty()) {
            return null;
        }

        String originPart = stripPathQueryAndFragment(url);
        String host;
        try {
            host = new URI(originPart).getHost();
        } catch (URISyntaxException exception) {
            return null;
        }
        return host == null || host.isEmpty() ? null : host;
    }

    private static String stripPathQueryAndFragment(String url) {
        int schemeEnd = url.indexOf("://");
        if (schemeEnd < 0) {
            return url;
        }

        int authorityStart = schemeEnd + 3;
        int end = url.length();
        for (int i = authorityStart; i < url.length(); i++) {
            char ch = url.charAt(i);
            if (ch == '/' || ch == '?' || ch == '#') {
                end = i;
                break;
            }
        }
        return url.substring(0, end);
    }

    static boolean isMediaCaptureResource(@Nullable String resource) {
        return PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(resource)
            || PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(resource);
    }

    static boolean grantsWithoutDialog(Decision decision, @Nullable String resource) {
        return decision == Decision.GRANT && isMediaCaptureResource(resource);
    }

    private static boolean isSameHost(@Nullable String requestHost, @Nullable String currentHost) {
        if (requestHost == null || requestHost.isEmpty() || currentHost == null || currentHost.isEmpty()) {
            return false;
        }
        return requestHost.equalsIgnoreCase(currentHost);
    }
}

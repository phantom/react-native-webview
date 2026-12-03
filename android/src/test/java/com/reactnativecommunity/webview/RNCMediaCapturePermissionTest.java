package com.reactnativecommunity.webview;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.webkit.PermissionRequest;

import org.junit.Test;

public class RNCMediaCapturePermissionTest {
    private static RNCMediaCapturePermission.Decision resolve(
        String grantType,
        String requestHost,
        String currentHost
    ) {
        return RNCMediaCapturePermission.resolveDecision(grantType, requestHost, currentHost);
    }

    @Test
    public void promptPolicyReturnsPrompt() {
        assertEquals(
            RNCMediaCapturePermission.Decision.PROMPT,
            resolve("prompt", "example.com", "example.com")
        );
    }

    @Test
    public void missingPolicyReturnsPrompt() {
        assertEquals(
            RNCMediaCapturePermission.Decision.PROMPT,
            resolve(null, "example.com", "example.com")
        );
    }

    @Test
    public void unknownPolicyReturnsPrompt() {
        assertEquals(
            RNCMediaCapturePermission.Decision.PROMPT,
            resolve("somethingElse", "example.com", "example.com")
        );
    }

    @Test
    public void denyPolicyReturnsDenyForEveryHost() {
        assertEquals(RNCMediaCapturePermission.Decision.DENY, resolve("deny", "example.com", "example.com"));
        assertEquals(RNCMediaCapturePermission.Decision.DENY, resolve("deny", "other.com", "example.com"));
        assertEquals(RNCMediaCapturePermission.Decision.DENY, resolve("deny", null, null));
    }

    @Test
    public void grantPolicyReturnsGrantForEveryHost() {
        assertEquals(RNCMediaCapturePermission.Decision.GRANT, resolve("grant", "example.com", "example.com"));
        assertEquals(RNCMediaCapturePermission.Decision.GRANT, resolve("grant", "other.com", "example.com"));
        assertEquals(RNCMediaCapturePermission.Decision.GRANT, resolve("grant", null, null));
    }

    @Test
    public void grantIfSameHostElsePromptGrantsSameHost() {
        assertEquals(
            RNCMediaCapturePermission.Decision.GRANT,
            resolve("grantIfSameHostElsePrompt", "example.com", "example.com")
        );
    }

    @Test
    public void grantIfSameHostElsePromptIgnoresHostCase() {
        assertEquals(
            RNCMediaCapturePermission.Decision.GRANT,
            resolve("grantIfSameHostElsePrompt", "Example.COM", "example.com")
        );
        assertEquals(
            RNCMediaCapturePermission.Decision.GRANT,
            resolve("grantIfSameHostElsePrompt", "example.com", "EXAMPLE.com")
        );
    }

    @Test
    public void grantIfSameHostElsePromptPromptsOtherHost() {
        assertEquals(
            RNCMediaCapturePermission.Decision.PROMPT,
            resolve("grantIfSameHostElsePrompt", "other.com", "example.com")
        );
    }

    @Test
    public void grantIfSameHostElsePromptPromptsWithoutBothHosts() {
        assertEquals(
            RNCMediaCapturePermission.Decision.PROMPT,
            resolve("grantIfSameHostElsePrompt", null, "example.com")
        );
        assertEquals(
            RNCMediaCapturePermission.Decision.PROMPT,
            resolve("grantIfSameHostElsePrompt", "example.com", null)
        );
        assertEquals(
            RNCMediaCapturePermission.Decision.PROMPT,
            resolve("grantIfSameHostElsePrompt", null, null)
        );
    }

    @Test
    public void grantIfSameHostElsePromptPromptsOnEmptyHost() {
        assertEquals(
            RNCMediaCapturePermission.Decision.PROMPT,
            resolve("grantIfSameHostElsePrompt", "", "example.com")
        );
        assertEquals(
            RNCMediaCapturePermission.Decision.PROMPT,
            resolve("grantIfSameHostElsePrompt", "example.com", "")
        );
        assertEquals(
            RNCMediaCapturePermission.Decision.PROMPT,
            resolve("grantIfSameHostElsePrompt", "", "")
        );
    }

    @Test
    public void grantIfSameHostElseDenyGrantsSameHost() {
        assertEquals(
            RNCMediaCapturePermission.Decision.GRANT,
            resolve("grantIfSameHostElseDeny", "example.com", "example.com")
        );
    }

    @Test
    public void grantIfSameHostElseDenyIgnoresHostCase() {
        assertEquals(
            RNCMediaCapturePermission.Decision.GRANT,
            resolve("grantIfSameHostElseDeny", "Example.COM", "example.com")
        );
    }

    @Test
    public void grantIfSameHostElseDenyDeniesOtherHost() {
        assertEquals(
            RNCMediaCapturePermission.Decision.DENY,
            resolve("grantIfSameHostElseDeny", "other.com", "example.com")
        );
    }

    @Test
    public void grantIfSameHostElseDenyDeniesWithoutBothHosts() {
        assertEquals(
            RNCMediaCapturePermission.Decision.DENY,
            resolve("grantIfSameHostElseDeny", null, "example.com")
        );
        assertEquals(
            RNCMediaCapturePermission.Decision.DENY,
            resolve("grantIfSameHostElseDeny", "example.com", null)
        );
        assertEquals(
            RNCMediaCapturePermission.Decision.DENY,
            resolve("grantIfSameHostElseDeny", null, null)
        );
        assertEquals(
            RNCMediaCapturePermission.Decision.DENY,
            resolve("grantIfSameHostElseDeny", "", "")
        );
    }

    @Test
    public void extractHostReadsHttpsUrl() {
        assertEquals(
            "example.com",
            RNCMediaCapturePermission.extractHost("https://example.com/callback")
        );
    }

    @Test
    public void extractHostReadsHttpUrlWithPortPathAndQuery() {
        assertEquals(
            "example.com",
            RNCMediaCapturePermission.extractHost("http://example.com:8443/a/b?c=d#frag")
        );
    }

    @Test
    public void extractHostReadsUrlWithUserInfo() {
        assertEquals(
            "example.com",
            RNCMediaCapturePermission.extractHost("https://user:secret@example.com/path")
        );
    }

    @Test
    public void extractHostIgnoresHostCase() {
        assertEquals(
            "Example.COM",
            RNCMediaCapturePermission.extractHost("https://Example.COM/path")
        );
    }

    @Test
    public void extractHostHandlesUnescapedFragmentAndQueryCharacters() {
        assertEquals(
            "example.com",
            RNCMediaCapturePermission.extractHost("https://example.com/#%")
        );
        assertEquals(
            "example.com",
            RNCMediaCapturePermission.extractHost("https://example.com:8443/a b?q=%#%")
        );
    }

    @Test
    public void extractHostHandlesUnderscoreHostnames() {
        assertEquals(
            "capture_dev.example.com",
            RNCMediaCapturePermission.extractHost("https://capture_dev.example.com/kyc")
        );
        assertEquals(
            "capture_dev.example.com",
            RNCMediaCapturePermission.extractHost("https://user:secret@capture_dev.example.com:8443/kyc?a=%#%")
        );
    }

    @Test
    public void extractHostReturnsNullForMalformedUnderscoreAuthority() {
        assertNull(RNCMediaCapturePermission.extractHost("https://capture_dev.example.com:notaport/kyc"));
        assertNull(RNCMediaCapturePermission.extractHost("https://user@:8443/kyc"));
    }

    @Test
    public void extractHostReturnsNullForMissingUrl() {
        assertNull(RNCMediaCapturePermission.extractHost(null));
        assertNull(RNCMediaCapturePermission.extractHost(""));
    }

    @Test
    public void extractHostReturnsNullForUrlWithoutHost() {
        assertNull(RNCMediaCapturePermission.extractHost("about:blank"));
        assertNull(RNCMediaCapturePermission.extractHost("/relative/path"));
        assertNull(RNCMediaCapturePermission.extractHost("example.com/path"));
        assertNull(RNCMediaCapturePermission.extractHost("https://"));
    }

    @Test
    public void extractHostReturnsNullForMalformedUrl() {
        assertNull(RNCMediaCapturePermission.extractHost("https://exa mple.com/path"));
        assertNull(RNCMediaCapturePermission.extractHost("not a url"));
    }

    @Test
    public void denyDecisionRemovesCameraAndMicrophoneResources() {
        String[] resources = {
            PermissionRequest.RESOURCE_VIDEO_CAPTURE,
            PermissionRequest.RESOURCE_AUDIO_CAPTURE,
        };

        assertArrayEquals(
            new String[0],
            RNCMediaCapturePermission.filterRequestedResources(
                RNCMediaCapturePermission.Decision.DENY,
                resources
            )
        );
    }

    @Test
    public void denyDecisionPreservesUnrelatedResources() {
        String[] resources = {
            PermissionRequest.RESOURCE_VIDEO_CAPTURE,
            PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID,
            PermissionRequest.RESOURCE_AUDIO_CAPTURE,
        };

        assertArrayEquals(
            new String[] { PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID },
            RNCMediaCapturePermission.filterRequestedResources(
                RNCMediaCapturePermission.Decision.DENY,
                resources
            )
        );
    }

    @Test
    public void denyDecisionKeepsNonMediaResources() {
        String[] resources = { PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID };

        assertArrayEquals(
            new String[] { PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID },
            RNCMediaCapturePermission.filterRequestedResources(
                RNCMediaCapturePermission.Decision.DENY,
                resources
            )
        );
    }

    @Test
    public void denyDecisionHandlesEmptyResourceList() {
        assertArrayEquals(
            new String[0],
            RNCMediaCapturePermission.filterRequestedResources(
                RNCMediaCapturePermission.Decision.DENY,
                new String[0]
            )
        );
    }

    @Test
    public void promptDecisionPreservesEveryResource() {
        String[] resources = { PermissionRequest.RESOURCE_VIDEO_CAPTURE };

        assertSame(
            resources,
            RNCMediaCapturePermission.filterRequestedResources(
                RNCMediaCapturePermission.Decision.PROMPT,
                resources
            )
        );
    }

    @Test
    public void grantDecisionPreservesEveryResource() {
        String[] resources = { PermissionRequest.RESOURCE_VIDEO_CAPTURE };

        assertSame(
            resources,
            RNCMediaCapturePermission.filterRequestedResources(
                RNCMediaCapturePermission.Decision.GRANT,
                resources
            )
        );
    }

    @Test
    public void isMediaCaptureResourceAcceptsCameraAndMicrophone() {
        assertTrue(RNCMediaCapturePermission.isMediaCaptureResource(PermissionRequest.RESOURCE_VIDEO_CAPTURE));
        assertTrue(RNCMediaCapturePermission.isMediaCaptureResource(PermissionRequest.RESOURCE_AUDIO_CAPTURE));
    }

    @Test
    public void isMediaCaptureResourceRejectsOtherResources() {
        assertFalse(RNCMediaCapturePermission.isMediaCaptureResource(PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID));
        assertFalse(RNCMediaCapturePermission.isMediaCaptureResource("RESOURCE_MIDI_SYSEX"));
        assertFalse(RNCMediaCapturePermission.isMediaCaptureResource(null));
    }

    @Test
    public void grantsWithoutDialogOnlyForGrantDecisionAndMediaResources() {
        assertTrue(RNCMediaCapturePermission.grantsWithoutDialog(
            RNCMediaCapturePermission.Decision.GRANT,
            PermissionRequest.RESOURCE_VIDEO_CAPTURE
        ));
        assertTrue(RNCMediaCapturePermission.grantsWithoutDialog(
            RNCMediaCapturePermission.Decision.GRANT,
            PermissionRequest.RESOURCE_AUDIO_CAPTURE
        ));
    }

    @Test
    public void grantsWithoutDialogRejectsNonMediaResources() {
        assertFalse(RNCMediaCapturePermission.grantsWithoutDialog(
            RNCMediaCapturePermission.Decision.GRANT,
            PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID
        ));
        assertFalse(RNCMediaCapturePermission.grantsWithoutDialog(
            RNCMediaCapturePermission.Decision.GRANT,
            null
        ));
    }

    @Test
    public void grantsWithoutDialogRejectsOtherDecisions() {
        assertFalse(RNCMediaCapturePermission.grantsWithoutDialog(
            RNCMediaCapturePermission.Decision.PROMPT,
            PermissionRequest.RESOURCE_VIDEO_CAPTURE
        ));
        assertFalse(RNCMediaCapturePermission.grantsWithoutDialog(
            RNCMediaCapturePermission.Decision.DENY,
            PermissionRequest.RESOURCE_VIDEO_CAPTURE
        ));
    }
}

package com.reactnativecommunity.webview;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.webkit.GeolocationPermissions;
import android.webkit.PermissionRequest;

import com.facebook.react.modules.core.PermissionAwareActivity;
import com.facebook.react.modules.core.PermissionListener;
import com.facebook.react.uimanager.ThemedReactContext;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowLooper;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class RNCWebChromeClientPermissionTest {
    public static class TestActivity extends Activity implements PermissionAwareActivity {
        String[] requested;
        PermissionListener listener;

        @Override
        public void requestPermissions(String[] permissions, int requestCode, PermissionListener listener) {
            this.requested = permissions;
            this.listener = listener;
        }
    }

    private RNCWebView webView;
    private ThemedReactContext context;
    private PermissionRequest request;
    private TestActivity activity;
    private RNCWebChromeClient client;

    @Before
    public void setUp() {
        activity = Robolectric.buildActivity(TestActivity.class).setup().get();
        context = mock(ThemedReactContext.class);
        webView = mock(RNCWebView.class);
        request = mock(PermissionRequest.class);
        when(webView.getThemedReactContext()).thenReturn(context);
        when(webView.getUrl()).thenReturn("https://id.onefootprint.com/kyc");
        when(context.getCurrentActivity()).thenReturn(activity);
        when(context.checkPermission(anyString(), anyInt(), anyInt())).thenReturn(PackageManager.PERMISSION_GRANTED);
        when(request.getOrigin()).thenReturn(Uri.parse("https://id.onefootprint.com"));
        when(request.getResources()).thenReturn(new String[] { PermissionRequest.RESOURCE_VIDEO_CAPTURE });
        client = new RNCWebChromeClient(webView);
    }

    @Test
    public void grantWithAndroidCameraPermissionSkipsWebDialog() {
        when(webView.getMediaCapturePermissionGrantType()).thenReturn("grant");

        client.onPermissionRequest(request);

        verify(request).grant(new String[] { PermissionRequest.RESOURCE_VIDEO_CAPTURE });
        assertNull(ShadowAlertDialog.getLatestAlertDialog());
        assertNull(activity.listener);
    }

    @Test
    public void denyRejectsCameraWithoutCheckingAndroidPermissionOrPrompting() {
        when(webView.getMediaCapturePermissionGrantType()).thenReturn("deny");

        client.onPermissionRequest(request);

        verify(request).deny();
        verify(context, never()).checkPermission(anyString(), anyInt(), anyInt());
        assertNull(ShadowAlertDialog.getLatestAlertDialog());
        assertNull(activity.listener);
    }

    @Test
    public void sameHostPoliciesGrantWithoutDialog() {
        for (String policy : new String[] { "grantIfSameHostElsePrompt", "grantIfSameHostElseDeny" }) {
            when(webView.getMediaCapturePermissionGrantType()).thenReturn(policy);
            client.onPermissionRequest(request);
        }

        verify(request, times(2)).grant(new String[] { PermissionRequest.RESOURCE_VIDEO_CAPTURE });
        assertNull(ShadowAlertDialog.getLatestAlertDialog());
    }

    @Test
    public void crossHostPromptShowsDialog() {
        when(webView.getMediaCapturePermissionGrantType()).thenReturn("grantIfSameHostElsePrompt");
        when(webView.getUrl()).thenReturn("https://example.com");

        client.onPermissionRequest(request);

        assertNotNull(ShadowAlertDialog.getLatestAlertDialog());
        verify(request, never()).grant(org.mockito.ArgumentMatchers.<String[]>any());
    }

    @Test
    public void crossHostDenyRejectsWithoutPrompt() {
        when(webView.getMediaCapturePermissionGrantType()).thenReturn("grantIfSameHostElseDeny");
        when(webView.getUrl()).thenReturn("https://example.com");

        client.onPermissionRequest(request);

        verify(request).deny();
        assertNull(ShadowAlertDialog.getLatestAlertDialog());
    }

    @Test
    public void missingCurrentUrlDoesNotTrustNavigationStartUrl() {
        when(webView.getMediaCapturePermissionGrantType()).thenReturn("grantIfSameHostElseDeny");
        when(webView.getUrl()).thenReturn(null);
        when(webView.getLastCommittedUrl()).thenReturn("https://id.onefootprint.com");

        client.onPermissionRequest(request);

        verify(request).deny();
        assertNull(ShadowAlertDialog.getLatestAlertDialog());
    }

    @Test
    public void emptyCurrentUrlFailsClosed() {
        when(webView.getMediaCapturePermissionGrantType()).thenReturn("grantIfSameHostElseDeny");
        when(webView.getUrl()).thenReturn("");
        when(webView.getLastCommittedUrl()).thenReturn("https://id.onefootprint.com");

        client.onPermissionRequest(request);

        verify(request).deny();
        assertNull(ShadowAlertDialog.getLatestAlertDialog());
    }

    @Test
    public void overlappingSameHostGrantDoesNotBreakOpenCrossHostDialog() {
        when(webView.getMediaCapturePermissionGrantType()).thenReturn("grantIfSameHostElsePrompt");
        when(webView.getUrl()).thenReturn("https://id.onefootprint.com/kyc");

        PermissionRequest crossOriginRequest = mock(PermissionRequest.class);
        when(crossOriginRequest.getOrigin()).thenReturn(Uri.parse("https://other.example.com"));
        when(crossOriginRequest.getResources()).thenReturn(new String[] { PermissionRequest.RESOURCE_VIDEO_CAPTURE });

        client.onPermissionRequest(crossOriginRequest);
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(dialog);

        client.onPermissionRequest(request);
        verify(request).grant(new String[] { PermissionRequest.RESOURCE_VIDEO_CAPTURE });

        ShadowLooper.runUiThreadTasksIncludingDelayedTasks();
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        verify(crossOriginRequest).grant(new String[] { PermissionRequest.RESOURCE_VIDEO_CAPTURE });
    }

    @Test
    public void overlappingSameHostGrantDoesNotBreakDenyOnOpenCrossHostDialog() {
        when(webView.getMediaCapturePermissionGrantType()).thenReturn("grantIfSameHostElsePrompt");
        when(webView.getUrl()).thenReturn("https://id.onefootprint.com/kyc");

        PermissionRequest crossOriginRequest = mock(PermissionRequest.class);
        when(crossOriginRequest.getOrigin()).thenReturn(Uri.parse("https://other.example.com"));
        when(crossOriginRequest.getResources()).thenReturn(new String[] { PermissionRequest.RESOURCE_VIDEO_CAPTURE });

        client.onPermissionRequest(crossOriginRequest);
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(dialog);

        client.onPermissionRequest(request);
        verify(request).grant(new String[] { PermissionRequest.RESOURCE_VIDEO_CAPTURE });

        dialog.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
        ShadowLooper.idleMainLooper();
        verify(crossOriginRequest).deny();
    }

    @Test
    public void overlappingAsyncMediaRequestsSettleIndependently() {
        when(webView.getMediaCapturePermissionGrantType()).thenReturn("grant");
        when(context.checkPermission(anyString(), anyInt(), anyInt())).thenReturn(PackageManager.PERMISSION_DENIED);

        PermissionRequest micRequest = mock(PermissionRequest.class);
        when(micRequest.getOrigin()).thenReturn(Uri.parse("https://id.onefootprint.com"));
        when(micRequest.getResources()).thenReturn(new String[] { PermissionRequest.RESOURCE_AUDIO_CAPTURE });

        client.onPermissionRequest(request);
        client.onPermissionRequest(micRequest);

        activity.listener.onRequestPermissionsResult(
            3,
            new String[] { Manifest.permission.CAMERA },
            new int[] { PackageManager.PERMISSION_GRANTED }
        );
        verify(request).grant(new String[] { PermissionRequest.RESOURCE_VIDEO_CAPTURE });
        verify(micRequest, never()).grant(org.mockito.ArgumentMatchers.<String[]>any());
        verify(micRequest, never()).deny();

        activity.listener.onRequestPermissionsResult(
            3,
            new String[] { Manifest.permission.RECORD_AUDIO },
            new int[] { PackageManager.PERMISSION_GRANTED }
        );
        verify(micRequest).grant(new String[] { PermissionRequest.RESOURCE_AUDIO_CAPTURE });
    }

    @Test
    public void synchronousGrantDoesNotDoubleSettleOnSubsequentOsCallback() {
        when(webView.getMediaCapturePermissionGrantType()).thenReturn("grant");

        client.onPermissionRequest(request);
        verify(request, times(1)).grant(new String[] { PermissionRequest.RESOURCE_VIDEO_CAPTURE });

        when(context.checkPermission(anyString(), anyInt(), anyInt())).thenReturn(PackageManager.PERMISSION_DENIED);
        GeolocationPermissions.Callback location = mock(GeolocationPermissions.Callback.class);
        client.onGeolocationPermissionsShowPrompt("https://example.com", location);
        activity.listener.onRequestPermissionsResult(
            3,
            new String[] { Manifest.permission.CAMERA },
            new int[] { PackageManager.PERMISSION_DENIED }
        );

        verify(request, times(1)).grant(new String[] { PermissionRequest.RESOURCE_VIDEO_CAPTURE });
        verify(request, never()).deny();
    }

    @Test
    public void synchronousDenyDoesNotDoubleSettleOnSubsequentOsCallback() {
        when(webView.getMediaCapturePermissionGrantType()).thenReturn("grant");
        when(request.getResources()).thenReturn(new String[] { "RESOURCE_MIDI_SYSEX" });

        client.onPermissionRequest(request);
        verify(request, times(1)).deny();

        when(context.checkPermission(anyString(), anyInt(), anyInt())).thenReturn(PackageManager.PERMISSION_DENIED);
        GeolocationPermissions.Callback location = mock(GeolocationPermissions.Callback.class);
        client.onGeolocationPermissionsShowPrompt("https://example.com", location);
        activity.listener.onRequestPermissionsResult(
            3,
            new String[] { Manifest.permission.CAMERA },
            new int[] { PackageManager.PERMISSION_DENIED }
        );

        verify(request, times(1)).deny();
    }

    @Test
    public void cancelledOsPromptGrantsAlreadyAcceptedResourceOnce() {
        when(webView.getMediaCapturePermissionGrantType()).thenReturn("grant");
        when(request.getResources()).thenReturn(new String[] {
            PermissionRequest.RESOURCE_VIDEO_CAPTURE,
            PermissionRequest.RESOURCE_AUDIO_CAPTURE
        });
        when(context.checkPermission(org.mockito.ArgumentMatchers.eq(Manifest.permission.CAMERA), anyInt(), anyInt()))
            .thenReturn(PackageManager.PERMISSION_GRANTED);
        when(context.checkPermission(org.mockito.ArgumentMatchers.eq(Manifest.permission.RECORD_AUDIO), anyInt(), anyInt()))
            .thenReturn(PackageManager.PERMISSION_DENIED);

        client.onPermissionRequest(request);
        activity.listener.onRequestPermissionsResult(3, new String[0], new int[0]);

        verify(request, times(1)).grant(new String[] { PermissionRequest.RESOURCE_VIDEO_CAPTURE });
        verify(request, never()).deny();
    }

    @Test
    public void grantStillRequiresAndroidCameraPermission() {
        when(webView.getMediaCapturePermissionGrantType()).thenReturn("grant");
        when(context.checkPermission(anyString(), anyInt(), anyInt())).thenReturn(PackageManager.PERMISSION_DENIED);

        client.onPermissionRequest(request);

        assertArrayEquals(new String[] { Manifest.permission.CAMERA }, activity.requested);
        assertNotNull(activity.listener);
        verify(request, never()).grant(org.mockito.ArgumentMatchers.<String[]>any());
        assertNull(ShadowAlertDialog.getLatestAlertDialog());
        activity.listener.onRequestPermissionsResult(3, activity.requested, new int[] { PackageManager.PERMISSION_DENIED });
        verify(request).deny();
    }

    @Test
    public void androidGrantCompletesMediaRequestWithoutWebDialog() {
        when(webView.getMediaCapturePermissionGrantType()).thenReturn("grant");
        when(context.checkPermission(anyString(), anyInt(), anyInt())).thenReturn(PackageManager.PERMISSION_DENIED);

        client.onPermissionRequest(request);
        activity.listener.onRequestPermissionsResult(3, activity.requested, new int[] { PackageManager.PERMISSION_GRANTED });

        verify(request).grant(new String[] { PermissionRequest.RESOURCE_VIDEO_CAPTURE });
        assertNull(ShadowAlertDialog.getLatestAlertDialog());
    }

    @Test
    public void geolocationResultDoesNotCompletePendingMediaRequest() {
        when(webView.getMediaCapturePermissionGrantType()).thenReturn("grant");
        when(context.checkPermission(anyString(), anyInt(), anyInt())).thenReturn(PackageManager.PERMISSION_DENIED);
        GeolocationPermissions.Callback location = mock(GeolocationPermissions.Callback.class);

        client.onGeolocationPermissionsShowPrompt("https://example.com", location);
        client.onPermissionRequest(request);
        activity.listener.onRequestPermissionsResult(3, new String[] { Manifest.permission.ACCESS_FINE_LOCATION },
            new int[] { PackageManager.PERMISSION_GRANTED });

        verify(location).invoke("https://example.com", true, false);
        verify(request, never()).grant(org.mockito.ArgumentMatchers.<String[]>any());
        verify(request, never()).deny();
        assertArrayEquals(new String[] { Manifest.permission.CAMERA }, activity.requested);
        activity.listener.onRequestPermissionsResult(3, activity.requested, new int[] { PackageManager.PERMISSION_GRANTED });
        verify(request).grant(new String[] { PermissionRequest.RESOURCE_VIDEO_CAPTURE });
    }

    @Test
    public void cancelledAndroidPermissionRequestDeniesCamera() {
        when(webView.getMediaCapturePermissionGrantType()).thenReturn("grant");
        when(context.checkPermission(anyString(), anyInt(), anyInt())).thenReturn(PackageManager.PERMISSION_DENIED);

        client.onPermissionRequest(request);
        activity.listener.onRequestPermissionsResult(3, new String[0], new int[0]);

        verify(request).deny();
        assertNull(ShadowAlertDialog.getLatestAlertDialog());
    }

    @Test
    public void cancelledOsPromptLeavesQueuedRequestPending() {
        when(webView.getMediaCapturePermissionGrantType()).thenReturn("grant");
        when(context.checkPermission(anyString(), anyInt(), anyInt())).thenReturn(PackageManager.PERMISSION_DENIED);

        PermissionRequest queuedRequest = mock(PermissionRequest.class);
        when(queuedRequest.getOrigin()).thenReturn(Uri.parse("https://id.onefootprint.com"));
        when(queuedRequest.getResources()).thenReturn(new String[] { PermissionRequest.RESOURCE_VIDEO_CAPTURE });

        client.onPermissionRequest(request);
        client.onPermissionRequest(queuedRequest);

        activity.listener.onRequestPermissionsResult(3, new String[0], new int[0]);

        verify(request).deny();
        verify(queuedRequest, never()).deny();

        activity.listener.onRequestPermissionsResult(3, activity.requested, new int[] { PackageManager.PERMISSION_GRANTED });

        verify(queuedRequest).grant(new String[] { PermissionRequest.RESOURCE_VIDEO_CAPTURE });
    }
}

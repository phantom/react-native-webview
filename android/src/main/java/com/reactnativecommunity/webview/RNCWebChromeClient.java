package com.reactnativecommunity.webview;

import android.Manifest;
import android.annotation.TargetApi;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.pm.PackageManager;
import android.util.Log;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Message;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.ConsoleMessage;
import android.webkit.GeolocationPermissions;
import android.webkit.JsPromptResult;
import android.webkit.JsResult;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;

import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.core.content.ContextCompat;

import com.facebook.react.bridge.Arguments;
import com.facebook.react.bridge.LifecycleEventListener;
import com.facebook.react.bridge.WritableMap;
import com.facebook.react.common.build.ReactBuildConfig;
import com.facebook.react.modules.core.PermissionAwareActivity;
import com.facebook.react.modules.core.PermissionListener;
import com.facebook.react.uimanager.UIManagerHelper;
import com.reactnativecommunity.webview.events.TopLoadingProgressEvent;
import com.reactnativecommunity.webview.events.TopOpenWindowEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class RNCWebChromeClient extends WebChromeClient implements LifecycleEventListener {
    private static final String TAG = RNCWebChromeClient.class.getSimpleName();
    protected static final FrameLayout.LayoutParams FULLSCREEN_LAYOUT_PARAMS = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER);

    protected static final int FULLSCREEN_SYSTEM_UI_VISIBILITY = View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION |
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN |
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
            View.SYSTEM_UI_FLAG_FULLSCREEN |
            View.SYSTEM_UI_FLAG_IMMERSIVE |
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;

    protected static final int COMMON_PERMISSION_REQUEST = 3;

    protected RNCWebView mWebView;

    protected View mVideoView;
    protected WebChromeClient.CustomViewCallback mCustomViewCallback;

    /*
     * - Permissions -
     * As native permissions are asynchronously handled by the PermissionListener, many fields have
     * to be stored to send permissions results to the webview
     */

    private static final class PendingMediaRequest {
        final PermissionRequest request;
        final Set<String> grantedPermissions = new LinkedHashSet<>();
        final Set<String> requestedAndroidPermissions = new LinkedHashSet<>();
        final List<String> alertPermissions = new ArrayList<>();
        private boolean settled = false;

        PendingMediaRequest(PermissionRequest request) {
            this.request = request;
        }

        void settle() {
            if (settled) {
                return;
            }
            settled = true;
            if (!grantedPermissions.isEmpty()) {
                request.grant(grantedPermissions.toArray(new String[0]));
            } else {
                request.deny();
            }
        }
    }

    // Media permission requests awaiting asynchronous OS permission results
    private final List<PendingMediaRequest> pendingMediaRequests = new ArrayList<>();

    // Webview geolocation permission callback
    protected GeolocationPermissions.Callback geolocationPermissionCallback;
    // Webview geolocation permission origin callback
    protected String geolocationPermissionOrigin;

    // true if native permissions dialog is shown, false otherwise
    protected boolean permissionsRequestShown = false;
    // Pending Android permissions for the next request
    protected List<String> pendingPermissions = new ArrayList<>();
    // Android permissions currently awaiting a response from the active OS dialog
    protected List<String> activeOsPermissions;
    // Media requests whose permissions belong to the active OS dialog
    private List<PendingMediaRequest> activeOsRequests = new ArrayList<>();

    protected RNCWebView.ProgressChangedFilter progressChangedFilter = null;
    protected boolean mAllowsProtectedMedia = false;

    protected boolean mHasOnOpenWindowEvent = false;

    public RNCWebChromeClient(RNCWebView webView) {
        this.mWebView = webView;
    }

    @Override
    public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, Message resultMsg) {

        final WebView newWebView = new WebView(view.getContext());

        if(mHasOnOpenWindowEvent) {
            newWebView.setWebViewClient(new WebViewClient(){
            @Override
            public boolean shouldOverrideUrlLoading (WebView subview, String url) {
                WritableMap event = Arguments.createMap();
                event.putString("targetUrl", url);

                ((RNCWebView) view).dispatchEvent(
                    view,
                    new TopOpenWindowEvent(RNCWebViewWrapper.getReactTagFromWebView(view), event)
                );

                return true;
            }
            });
        }

        final WebView.WebViewTransport transport = (WebView.WebViewTransport) resultMsg.obj;
        transport.setWebView(newWebView);
        resultMsg.sendToTarget();

        return true;
    }

    @Override
    public boolean onConsoleMessage(ConsoleMessage message) {
        if (ReactBuildConfig.DEBUG) {
            return super.onConsoleMessage(message);
        }
        // Ignore console logs in non debug builds.
        return true;
    }

    @Override
    public void onProgressChanged(WebView webView, int newProgress) {
        super.onProgressChanged(webView, newProgress);
        final String url = webView.getUrl();
        if (progressChangedFilter.isWaitingForCommandLoadUrl()) {
            return;
        }
        int reactTag = RNCWebViewWrapper.getReactTagFromWebView(webView);
        WritableMap event = Arguments.createMap();
        event.putDouble("target", reactTag);
        event.putString("title", webView.getTitle());
        event.putString("url", url);
        event.putBoolean("canGoBack", webView.canGoBack());
        event.putBoolean("canGoForward", webView.canGoForward());
        event.putDouble("progress", (float) newProgress / 100);

        UIManagerHelper.getEventDispatcherForReactTag(this.mWebView.getThemedReactContext(), reactTag).dispatchEvent(new TopLoadingProgressEvent(reactTag, event));
    }

    @Override
    public void onPermissionRequest(final PermissionRequest request) {
        Uri requestOrigin = request.getOrigin();
        RNCMediaCapturePermission.Decision decision = RNCMediaCapturePermission.resolveDecision(
            mWebView.getMediaCapturePermissionGrantType(),
            requestOrigin != null ? requestOrigin.getHost() : null,
            RNCMediaCapturePermission.extractHost(mWebView.getUrl())
        );

        String[] requestedResources = RNCMediaCapturePermission.filterRequestedResources(
            decision,
            request.getResources()
        );

        if (requestedResources.length == 0) {
            request.deny();
            return;
        }

        PendingMediaRequest requestState = new PendingMediaRequest(request);

        for (String requestedResource : requestedResources) {
            processRequestedResource(requestState, decision, requestedResource);
        }

        // if we have alerts in progress we will handle below with the last alert
        if (!requestState.alertPermissions.isEmpty()) {
            return;
        }

        finishOrRequestOsPermissions(requestState);
    }

    private void processRequestedResource(
        PendingMediaRequest requestState,
        RNCMediaCapturePermission.Decision decision,
        String requestedResource
    ) {
        String androidPermission = null;
        String requestPermissionIdentifier = null;

        if (requestedResource.equals(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) {
            androidPermission = Manifest.permission.RECORD_AUDIO;
            requestPermissionIdentifier = "microphone";
        } else if (requestedResource.equals(PermissionRequest.RESOURCE_VIDEO_CAPTURE)) {
            androidPermission = Manifest.permission.CAMERA;
            requestPermissionIdentifier = "camera";
        } else if (requestedResource.equals(PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID)) {
            if (mAllowsProtectedMedia) {
                requestState.grantedPermissions.add(requestedResource);
            } else {
                // TODO: Make sure this is properly taken care of too
                /**
                * Legacy handling (Kept in case it was working under some conditions (given Android version or something))
                *
                * Try to ask user to grant permission using Activity.requestPermissions
                *
                * Find more details here: https://github.com/react-native-webview/react-native-webview/pull/2732
                */
                androidPermission = PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID;
            }
        }

        // TODO: RESOURCE_MIDI_SYSEX, RESOURCE_PROTECTED_MEDIA_ID.
        if (androidPermission == null) {
            return;
        }

        if (ContextCompat.checkSelfPermission(this.mWebView.getThemedReactContext(), androidPermission) == PackageManager.PERMISSION_GRANTED) {
            if (RNCMediaCapturePermission.grantsWithoutDialog(decision, requestedResource)) {
                requestState.grantedPermissions.add(requestedResource);
                return;
            }
            showMediaPermissionAlert(requestState, requestedResource, androidPermission, requestPermissionIdentifier);
        } else {
            requestState.requestedAndroidPermissions.add(androidPermission);
        }
    }

    private void showMediaPermissionAlert(
        PendingMediaRequest requestState,
        String requestedResource,
        String androidPermission,
        String requestPermissionIdentifier
    ) {
        Activity activity = this.mWebView.getThemedReactContext().getCurrentActivity();
        if (activity == null) {
            // We just skip this one, but it should never happen
            Log.w(TAG, "Current activity is null, cannot show AlertDialog. Denying permission request.");
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setMessage(this.makeAlertMessage(requestState.request, requestPermissionIdentifier));
        builder.setCancelable(false);
        builder.setPositiveButton("Allow", (dialog, which) -> {
            requestState.grantedPermissions.add(requestedResource);
            finishAlertStep(requestState, androidPermission);
        });
        builder.setNegativeButton("Deny", (dialog, which) -> {
            finishAlertStep(requestState, androidPermission);
        });
        AlertDialog alertDialog = builder.create();
        alertDialog.show();
        requestState.alertPermissions.add(androidPermission);
        //Delay making `allow` clickable for 500ms to avoid unwanted presses.
        Button posButton = alertDialog.getButton(AlertDialog.BUTTON_POSITIVE);
        posButton.setEnabled(false);
        this.runDelayed(() -> posButton.setEnabled(true), 500);
    }

    private void finishAlertStep(PendingMediaRequest requestState, String androidPermission) {
        requestState.alertPermissions.remove(androidPermission);
        if (!requestState.alertPermissions.isEmpty()) {
            return;
        }
        finishOrRequestOsPermissions(requestState);
    }

    private void finishOrRequestOsPermissions(PendingMediaRequest requestState) {
        if (requestState.requestedAndroidPermissions.isEmpty()) {
            requestState.settle();
            return;
        }
        pendingMediaRequests.add(requestState);
        try {
            requestPermissions(new ArrayList<>(requestState.requestedAndroidPermissions));
        } catch (RuntimeException exception) {
            pendingMediaRequests.remove(requestState);
            throw exception;
        }
    }

    private String makeAlertMessage(PermissionRequest request, String requestIdentifier) {
      Uri originUri = request.getOrigin();
      String host = originUri.getHost();
      return String.format("Allow " + host  + " to use your " + requestIdentifier + "?");
    }

    private void runDelayed(Runnable function, long delayMillis) {
        Handler handler = new Handler();
        handler.postDelayed(function, delayMillis);
    }

    @Override
    public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback callback) {

        if (ContextCompat.checkSelfPermission(this.mWebView.getThemedReactContext(), Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {

            /*
             * Keep the trace of callback and origin for the async permission request
             */
            geolocationPermissionCallback = callback;
            geolocationPermissionOrigin = origin;

            requestPermissions(Collections.singletonList(Manifest.permission.ACCESS_FINE_LOCATION));

        } else {
            String alertMessage = String.format("Allow %s to use your location?", origin);
            Activity activity = this.mWebView.getThemedReactContext().getCurrentActivity();
            if (activity == null) {
                Log.w(TAG, "Current activity is null, cannot show AlertDialog. Calling negative callback.");
                callback.invoke(origin, false, false);
                return;
            }
            AlertDialog.Builder builder = new AlertDialog.Builder(activity);
            builder.setMessage(alertMessage);
            builder.setCancelable(false);
            builder.setPositiveButton("Allow", (dialog, which) -> {
                callback.invoke(origin, true, false);
            });
            builder.setNegativeButton("Don't allow", (dialog, which) -> {
                callback.invoke(origin, false, false);
            });
            AlertDialog alertDialog = builder.create();
            alertDialog.show();
            //Delay making `allow` clickable for 500ms to avoid unwanted presses.
            Button posButton = alertDialog.getButton(AlertDialog.BUTTON_POSITIVE);
            posButton.setEnabled(false);
            this.runDelayed(() -> posButton.setEnabled(true), 500);

        }
    }

    private PermissionAwareActivity getPermissionAwareActivity() {
        Activity activity = this.mWebView.getThemedReactContext().getCurrentActivity();
        if (activity == null) {
            throw new IllegalStateException("Tried to use permissions API while not attached to an Activity.");
        } else if (!(activity instanceof PermissionAwareActivity)) {
            throw new IllegalStateException("Tried to use permissions API but the host Activity doesn't implement PermissionAwareActivity.");
        }
        return (PermissionAwareActivity) activity;
    }

    private synchronized void requestPermissions(List<String> permissions) {
        /*
         * If permissions request dialog is displayed on the screen and another request is sent to the
         * activity, the last permission asked is skipped. As a work-around, we use pendingPermissions
         * to store next required permissions.
         */

        if (permissionsRequestShown) {
            pendingPermissions.addAll(permissions);
            return;
        }

        PermissionAwareActivity activity = getPermissionAwareActivity();
        permissionsRequestShown = true;
        activeOsPermissions = new ArrayList<>(permissions);
        captureActiveOsRequests(permissions);

        activity.requestPermissions(
                permissions.toArray(new String[0]),
                COMMON_PERMISSION_REQUEST,
                webviewPermissionsListener
        );

        // Pending permissions have been sent, the list can be cleared
        pendingPermissions.clear();
    }


    private static @Nullable String mapAndroidPermissionToWebResource(String permission) {
        if (Manifest.permission.RECORD_AUDIO.equals(permission)) {
            return PermissionRequest.RESOURCE_AUDIO_CAPTURE;
        }
        if (Manifest.permission.CAMERA.equals(permission)) {
            return PermissionRequest.RESOURCE_VIDEO_CAPTURE;
        }
        if (PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID.equals(permission)) {
            return PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID;
        }
        return null;
    }

    private void handleGeolocationPermissionResult(String permission, boolean granted) {
        if (Manifest.permission.ACCESS_FINE_LOCATION.equals(permission)
                && geolocationPermissionCallback != null
                && geolocationPermissionOrigin != null) {
            geolocationPermissionCallback.invoke(geolocationPermissionOrigin, granted, false);
            geolocationPermissionCallback = null;
            geolocationPermissionOrigin = null;
        }
    }

    private void captureActiveOsRequests(List<String> permissions) {
        activeOsRequests = new ArrayList<>();
        for (PendingMediaRequest requestState : pendingMediaRequests) {
            for (String permission : permissions) {
                if (requestState.requestedAndroidPermissions.contains(permission)) {
                    activeOsRequests.add(requestState);
                    break;
                }
            }
        }
    }

    private void settleCancelledMediaRequests(
        List<PendingMediaRequest> cancelledRequests,
        List<String> cancelledPermissions
    ) {
        for (PendingMediaRequest requestState : cancelledRequests) {
            boolean updated = false;
            for (String permission : cancelledPermissions) {
                if (requestState.requestedAndroidPermissions.remove(permission)) {
                    updated = true;
                }
            }
            if (updated && requestState.requestedAndroidPermissions.isEmpty()) {
                pendingMediaRequests.remove(requestState);
                requestState.settle();
            }
        }
    }

    private void settleMediaRequests(String[] permissions, int[] grantResults) {
        Iterator<PendingMediaRequest> iterator = pendingMediaRequests.iterator();
        while (iterator.hasNext()) {
            PendingMediaRequest requestState = iterator.next();
            boolean updated = false;
            for (int i = 0; i < permissions.length; i++) {
                String permission = permissions[i];
                if (requestState.requestedAndroidPermissions.remove(permission)) {
                    updated = true;
                    if (grantResults[i] == PackageManager.PERMISSION_GRANTED) {
                        String webResource = mapAndroidPermissionToWebResource(permission);
                        if (webResource != null) {
                            requestState.grantedPermissions.add(webResource);
                        }
                    }
                }
            }
            if (updated && requestState.requestedAndroidPermissions.isEmpty()) {
                iterator.remove();
                requestState.settle();
            }
        }
    }

    private PermissionListener webviewPermissionsListener = (requestCode, permissions, grantResults) -> {
        permissionsRequestShown = false;

        List<String> completedOsPermissions = activeOsPermissions;
        List<PendingMediaRequest> completedOsRequests = activeOsRequests;
        activeOsPermissions = null;
        activeOsRequests = Collections.emptyList();

        if (permissions.length == 0 && completedOsPermissions != null) {
            for (String permission : completedOsPermissions) {
                handleGeolocationPermissionResult(permission, false);
            }
            settleCancelledMediaRequests(completedOsRequests, completedOsPermissions);
        } else {
            for (int i = 0; i < permissions.length; i++) {
                handleGeolocationPermissionResult(
                    permissions[i],
                    grantResults[i] == PackageManager.PERMISSION_GRANTED
                );
            }
            settleMediaRequests(permissions, grantResults);
        }

        if (!pendingPermissions.isEmpty()) {
            requestPermissions(pendingPermissions);
            return false;
        }

        return true;
    };

    protected void openFileChooser(ValueCallback<Uri> filePathCallback, String acceptType) {
      this.mWebView.getThemedReactContext().getNativeModule(RNCWebViewModule.class).startPhotoPickerIntent(filePathCallback, acceptType);
    }

    protected void openFileChooser(ValueCallback<Uri> filePathCallback) {
      this.mWebView.getThemedReactContext().getNativeModule(RNCWebViewModule.class).startPhotoPickerIntent(filePathCallback, "");
    }

    protected void openFileChooser(ValueCallback<Uri> filePathCallback, String acceptType, String capture) {
      this.mWebView.getThemedReactContext().getNativeModule(RNCWebViewModule.class).startPhotoPickerIntent(filePathCallback, acceptType);
    }

    @Override
    public boolean onShowFileChooser(WebView webView, ValueCallback<Uri[]> filePathCallback, FileChooserParams fileChooserParams) {
        String[] acceptTypes = fileChooserParams.getAcceptTypes();
        boolean allowMultiple = fileChooserParams.getMode() == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE;

        return this.mWebView.getThemedReactContext().getNativeModule(RNCWebViewModule.class).startPhotoPickerIntent(filePathCallback, acceptTypes, allowMultiple, fileChooserParams.isCaptureEnabled());
    }

    @Override
    public void onHostResume() {
        if (mVideoView != null && mVideoView.getSystemUiVisibility() != FULLSCREEN_SYSTEM_UI_VISIBILITY) {
            mVideoView.setSystemUiVisibility(FULLSCREEN_SYSTEM_UI_VISIBILITY);
        }
    }

    @Override
    public void onHostPause() { }

    @Override
    public void onHostDestroy() { }

    protected ViewGroup getRootView() {
        return this.mWebView.getThemedReactContext().getCurrentActivity().findViewById(android.R.id.content);
    }

    public void setProgressChangedFilter(RNCWebView.ProgressChangedFilter filter) {
        progressChangedFilter = filter;
    }

    /**
     * Set whether or not protected media should be allowed
     * /!\ Setting this to false won't revoke permission already granted to the current webpage.
     * In order to do so, you'd need to reload the page /!\
     */
    public void setAllowsProtectedMedia(boolean enabled) {
      mAllowsProtectedMedia = enabled;
    }

    public void setHasOnOpenWindowEvent(boolean hasEvent) {
      mHasOnOpenWindowEvent = hasEvent;
    }

    /**
     * Security: Prevent dialogs from being presented when webview is inactive.
     */
    @Override
    public boolean onJsAlert(WebView view, String url, String message, JsResult result) {
        if (!mWebView.isActive()) {
            result.cancel();
            return true;  // Consumed - don't show default dialog
        }
        return false;  // Show default system dialog
    }

    @Override
    public boolean onJsConfirm(WebView view, String url, String message, JsResult result) {
        if (!mWebView.isActive()) {
            result.cancel();
            return true;
        }
        return false;
    }

    @Override
    public boolean onJsPrompt(WebView view, String url, String message, String defaultValue, JsPromptResult result) {
        if (!mWebView.isActive()) {
            result.cancel();
            return true;
        }
        return false;
    }

    @Override
    public boolean onJsBeforeUnload(WebView view, String url, String message, JsResult result) {
        result.confirm();
        return true;  // Consumed - don't show default dialog
    }
}

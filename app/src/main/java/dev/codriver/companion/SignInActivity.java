package dev.codriver.companion;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

public final class SignInActivity extends Activity {
    private static final AtomicBoolean ACTIVE = new AtomicBoolean();
    private static final String TAG = "CompanionSignIn";
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Runnable timeout = this::finish;
    private volatile ServerSocket listener;
    private volatile Socket activeSocket;
    private volatile boolean stopped;
    private String callback;
    private boolean accepted;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent launch = new Intent(getIntent());
        getIntent().setData(null);
        if (savedInstanceState != null) {
            finish();
            return;
        }
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int inset = Math.round(48 * getResources().getDisplayMetrics().density);
        content.setPadding(inset / 2, inset, inset / 2, inset);
        TextView status = new TextView(this);
        status.setText(R.string.waiting);
        content.addView(status);
        Button action = new Button(this);
        action.setText(R.string.cancel);
        action.setOnClickListener(view -> finish());
        content.addView(action);
        setContentView(content);
        mainHandler.postDelayed(timeout, ProtocolV2.ATTEMPT_MS);
        new Thread(() -> {
            ProtocolV2.Attempt start = parse(launch);
            if (stopped || start == null || !ACTIVE.compareAndSet(false, true)) {
                runOnUiThread(this::finish);
                return;
            }
            if (!LaunchReplayGuard.claim(this, start, System.currentTimeMillis() / 1000)) {
                ACTIVE.set(false);
                runOnUiThread(this::finish);
                return;
            }
            listen(start);
        }, "companion-sign-in").start();
    }

    private static ProtocolV2.Attempt parse(Intent intent) {
        Uri uri = intent.getData();
        try {
            if (!Intent.ACTION_VIEW.equals(intent.getAction()) || uri == null || uri.toString().length() > 4096 ||
                    !"codriver-companion".equals(uri.getScheme()) || !"signin".equals(uri.getEncodedAuthority()) ||
                    !"/v2".equals(uri.getEncodedPath()) || uri.getFragment() != null ||
                    uri.getQueryParameterNames().size() != 4) return null;
            String id = single(uri, "id");
            String vault = single(uri, "vault");
            if (!ProtocolV2.validId(id) || !VaultRegistration.validName(vault)) return null;
            byte[] plaintext = PairingKey.openAttempt(id, vault, single(uri, "enc"), single(uri, "sealed"));
            try {
                return ProtocolV2.parseLaunch(id, vault, plaintext, System.currentTimeMillis() / 1000);
            } finally {
                Arrays.fill(plaintext, (byte) 0);
            }
        } catch (Exception invalid) {
            return null;
        }
    }

    private void listen(ProtocolV2.Attempt start) {
        long deadline = SystemClock.elapsedRealtime() + ProtocolV2.ATTEMPT_MS;
        try (ServerSocket server = new ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))) {
            listener = server;
            server.setSoTimeout(500);
            int port = server.getLocalPort();
            Uri ready = returnUri(start, "ready", port, true);
            runOnUiThread(() -> {
                if (stopped) return;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, ready).setPackage("md.obsidian"));
                    Log.i(TAG, "READY_SENT");
                } catch (RuntimeException unavailable) {
                    finish();
                }
            });
            while (!stopped && SystemClock.elapsedRealtime() < deadline) {
                try (Socket socket = server.accept()) {
                    activeSocket = socket;
                    socket.setSoTimeout(750);
                    if (!stopped) handle(socket, start, port, deadline);
                } catch (SocketTimeoutException ignored) {
                    // Check the attempt deadline after each timeout.
                } catch (IOException | IllegalArgumentException invalid) {
                    // Invalid clients do not terminate a pending attempt.
                } finally {
                    activeSocket = null;
                }
            }
        } catch (IOException | GeneralSecurityException failure) {
            if (!stopped) Log.w(TAG, "LISTENER_UNAVAILABLE");
        } finally {
            callback = null;
            listener = null;
            ACTIVE.set(false);
            Log.i(TAG, "LISTENER_STOPPED");
            mainHandler.removeCallbacks(timeout);
            runOnUiThread(this::finish);
        }
    }

    private void handle(Socket socket, ProtocolV2.Attempt start, int port, long deadline) throws IOException, GeneralSecurityException {
        BufferedInputStream input = new BufferedInputStream(socket.getInputStream());
        BufferedOutputStream output = new BufferedOutputStream(socket.getOutputStream());
        String request = LoopbackHttp.readLine(input, 8500);
        String host = null;
        int remaining = 8192;
        while (!stopped && SystemClock.elapsedRealtime() < deadline) {
            String line = LoopbackHttp.readLine(input, 2048);
            if (line.isEmpty()) break;
            remaining -= line.length() + 2;
            int colon = line.indexOf(':');
            if (remaining < 0 || colon < 1) return;
            if (line.substring(0, colon).toLowerCase(Locale.ROOT).equals("host")) {
                if (host != null) return;
                host = line.substring(colon + 1).trim();
            }
        }
        if (stopped || SystemClock.elapsedRealtime() >= deadline || !("127.0.0.1:" + port).equals(host) ||
                !request.startsWith("GET /") || !request.endsWith(" HTTP/1.1")) return;
        String path = request.substring(4, request.length() - 9);
        if (path.startsWith("//") || path.indexOf('#') >= 0 || path.indexOf('\r') >= 0 || path.contains(" ")) return;
        Uri uri = Uri.parse("http://127.0.0.1:" + port + path);
        if ("/auth/callback".equals(uri.getEncodedPath()) && !accepted &&
                ProtocolV2.same(start.state(), single(uri, "state"))) {
            String query = uri.getEncodedQuery();
            String payload = ProtocolV2.encode(query.getBytes(StandardCharsets.UTF_8));
            if (payload.length() > 11000) return;
            callback = payload;
            accepted = true;
            String link = returnUri(start, "callback", port, false).toString().replace("&", "&amp;");
            LoopbackHttp.respond(output, "200 OK", "<!doctype html><meta name=\"viewport\" content=\"width=device-width\">"
                    + "<title>CoDriver Companion</title><h1>Return to CoDriver</h1>"
                    + "<p><a href=\"" + link + "\">Open Obsidian</a></p>", "text/html");
            Log.i(TAG, "CALLBACK_RECEIVED");
        } else if ("/handoff".equals(uri.getEncodedPath()) && callback != null && validProof(start, uri, "handoff", port)) {
            String envelope = ProtocolV2.envelope(start, port, callback);
            callback = null;
            stopped = true;
            LoopbackHttp.respond(output, "200 OK", envelope, "text/plain");
            Log.i(TAG, "HANDOFF_CONSUMED");
        } else if ("/cancel".equals(uri.getEncodedPath()) && validProof(start, uri, "cancel", port)) {
            callback = null;
            stopped = true;
            LoopbackHttp.respond(output, "200 OK", "Cancelled", "text/plain");
        } else {
            LoopbackHttp.respond(output, "410 Gone", "No pending callback", "text/plain");
        }
    }

    private static boolean validProof(ProtocolV2.Attempt start, Uri uri, String phase, int port) throws GeneralSecurityException {
        return uri.getQueryParameterNames().size() == 1 &&
                ProtocolV2.same(ProtocolV2.mac(start, phase, port, ""), single(uri, "proof"));
    }

    private static Uri returnUri(ProtocolV2.Attempt start, String phase, int port, boolean includePort) throws GeneralSecurityException {
        Uri.Builder uri = Uri.parse(ProtocolV2.RETURN_ACTION).buildUpon()
                .appendQueryParameter("vault", start.vault()).appendQueryParameter("id", start.id())
                .appendQueryParameter("phase", phase).appendQueryParameter("mac", ProtocolV2.mac(start, phase, port, ""));
        if (includePort) uri.appendQueryParameter("port", Integer.toString(port));
        return uri.build();
    }

    private static String single(Uri uri, String name) {
        var values = uri.getQueryParameters(name);
        return values.size() == 1 ? values.get(0) : "";
    }

    @Override
    protected void onDestroy() {
        stopped = true;
        mainHandler.removeCallbacks(timeout);
        try { if (activeSocket != null) activeSocket.close(); } catch (IOException ignored) { }
        try { if (listener != null) listener.close(); } catch (IOException ignored) { }
        super.onDestroy();
    }
}

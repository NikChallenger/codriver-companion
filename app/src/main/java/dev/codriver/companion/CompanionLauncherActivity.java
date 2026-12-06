package dev.codriver.companion;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.widget.Toast;

public final class CompanionLauncherActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Uri data = getIntent().getData();
        if (savedInstanceState != null || !Intent.ACTION_VIEW.equals(getIntent().getAction()) ||
                data == null || data.toString().length() > 4096 || !"codriver-companion".equals(data.getScheme()) ||
                !"app".equals(data.getEncodedAuthority()) || data.getFragment() != null) {
            finish();
            return;
        }
        if ("/pair/v2".equals(data.getEncodedPath())) {
            pair(data);
            return;
        }
        if (!"/open".equals(data.getEncodedPath())) {
            finish();
            return;
        }
        if (data.getEncodedQuery() == null) {
            VaultRegistration.open(this, null);
            return;
        }
        String name = data.getQueryParameter("vault");
        if (data.getQueryParameterNames().size() != 1 || data.getQueryParameters("vault").size() != 1 ||
                !VaultRegistration.validName(name)) {
            finish();
            return;
        }
        VaultRegistration.open(this, name);
    }

    private void pair(Uri data) {
        String vault = data.getQueryParameter("vault");
        String request = data.getQueryParameter("request");
        if (!VaultRegistration.validName(vault) || request == null ||
                !request.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}") ||
                data.getQueryParameterNames().size() != 2 ||
                data.getQueryParameters("vault").size() != 1 || data.getQueryParameters("request").size() != 1) {
            finish();
            return;
        }
        long requestReceivedAt = SystemClock.elapsedRealtime();
        new Thread(() -> {
            try {
                byte[] publicKey = PairingKey.publicKey();
                String fingerprint = PairingKey.fingerprint(publicKey);
                Uri response = Uri.parse("obsidian://codriver-companion-pair-v2").buildUpon()
                        .appendQueryParameter("vault", vault)
                        .appendQueryParameter("request", request)
                        .appendQueryParameter("key", ProtocolV2.encode(publicKey))
                        .build();
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    AlertDialog dialog = new AlertDialog.Builder(this)
                            .setTitle(R.string.key_fingerprint)
                            .setView(R.layout.pairing_dialog)
                            .setPositiveButton(R.string.send_public_key, (ignored, which) -> {
                                try {
                                    startActivity(new Intent(Intent.ACTION_VIEW, response).setPackage("md.obsidian"));
                                    new PairingStatus(this).recordDispatch(requestReceivedAt);
                                } catch (ActivityNotFoundException unavailable) {
                                    Toast.makeText(this, R.string.obsidian_unavailable, Toast.LENGTH_SHORT).show();
                                }
                                finish();
                            })
                            .setNegativeButton(android.R.string.cancel, (ignored, which) -> finish())
                            .setOnCancelListener(ignored -> finish())
                            .show();
                    FingerprintDialog.configure(this, dialog, vault, fingerprint);
                });
            } catch (Exception unavailable) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    Toast.makeText(this, R.string.pairing_unavailable, Toast.LENGTH_SHORT).show();
                    finish();
                });
            }
        }, "companion-pairing").start();
    }
}

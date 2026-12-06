package dev.codriver.companion;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

public final class MainActivity extends Activity {
    private static final String HELP_EXPANDED = "help-expanded";

    private final Runnable refreshStatus = this::refreshPairingStatus;
    private PairingStatus pairingStatus;
    private View home;
    private TextView statusRow;
    private Button helpToggle;
    private View helpContent;
    private View afterSignIn;
    private Button fingerprintButton;
    private AlertDialog fingerprintDialog;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setBackgroundDrawableResource(R.color.pairing_surface);
        setContentView(R.layout.pairing_home);
        pairingStatus = new PairingStatus(this);
        home = findViewById(R.id.pairing_home);
        statusRow = findViewById(R.id.pairing_status_row);
        helpToggle = findViewById(R.id.pairing_help_toggle);
        helpContent = findViewById(R.id.pairing_help_content);
        afterSignIn = findViewById(R.id.pairing_after_sign_in);
        fingerprintButton = findViewById(R.id.pairing_fingerprint_button);
        home.setOnApplyWindowInsetsListener((view, insets) -> {
            var bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        helpToggle.setOnClickListener(view -> setHelpExpanded(helpContent.getVisibility() != View.VISIBLE));
        fingerprintButton.setOnClickListener(view -> showFingerprint());
        setHelpExpanded(savedInstanceState != null && savedInstanceState.getBoolean(HELP_EXPANDED));
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshPairingStatus();
    }

    @Override
    protected void onStop() {
        home.removeCallbacks(refreshStatus);
        dismissFingerprint();
        super.onStop();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putBoolean(HELP_EXPANDED, helpContent.getVisibility() == View.VISIBLE);
        super.onSaveInstanceState(outState);
    }

    private void setHelpExpanded(boolean expanded) {
        helpContent.setVisibility(expanded ? View.VISIBLE : View.GONE);
        helpToggle.setCompoundDrawablesRelativeWithIntrinsicBounds(
                0, 0, expanded ? R.drawable.pairing_chevron_up : R.drawable.pairing_chevron, 0);
        helpToggle.setStateDescription(getString(expanded
                ? R.string.pairing_help_expanded : R.string.pairing_help_collapsed));
    }

    private void refreshPairingStatus() {
        home.removeCallbacks(refreshStatus);
        boolean sent = pairingStatus.keySent();
        statusRow.setText(sent ? R.string.pairing_status_sent : R.string.pairing_status_unsent);
        statusRow.setTextColor(getColor(sent ? R.color.pairing_sent_text : R.color.pairing_unsent_text));
        statusRow.setBackgroundTintList(ColorStateList.valueOf(getColor(
                sent ? R.color.pairing_sent_background : R.color.pairing_unsent_background)));
        helpToggle.setVisibility(sent ? View.GONE : View.VISIBLE);
        if (sent) setHelpExpanded(false);
        afterSignIn.setVisibility(sent ? View.VISIBLE : View.GONE);

        long remaining = pairingStatus.verificationRemaining();
        fingerprintButton.setVisibility(remaining > 0 ? View.VISIBLE : View.GONE);
        if (remaining > 0) {
            home.postDelayed(refreshStatus, remaining);
        } else {
            dismissFingerprint();
        }
    }

    private void dismissFingerprint() {
        if (fingerprintDialog != null) {
            fingerprintDialog.dismiss();
            fingerprintDialog = null;
        }
    }

    private void showFingerprint() {
        if (pairingStatus.verificationRemaining() == 0) {
            refreshPairingStatus();
            return;
        }
        fingerprintButton.setEnabled(false);
        new Thread(() -> {
            try {
                String fingerprint = PairingKey.fingerprint(PairingKey.publicKey());
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    fingerprintButton.setEnabled(true);
                    if (!hasWindowFocus() || pairingStatus.verificationRemaining() == 0) return;
                    fingerprintDialog = new AlertDialog.Builder(this)
                            .setTitle(R.string.key_fingerprint)
                            .setView(R.layout.pairing_dialog)
                            .setPositiveButton(android.R.string.ok, null)
                            .show();
                    FingerprintDialog.configure(this, fingerprintDialog, null, fingerprint);
                });
            } catch (Exception unavailable) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    fingerprintButton.setEnabled(true);
                    Toast.makeText(this, R.string.pairing_unavailable, Toast.LENGTH_SHORT).show();
                });
            }
        }, "companion-fingerprint").start();
    }
}

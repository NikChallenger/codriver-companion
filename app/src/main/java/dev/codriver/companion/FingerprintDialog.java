package dev.codriver.companion;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

final class FingerprintDialog {
    static void configure(Activity activity, AlertDialog dialog, String vault, String fingerprint) {
        TextView vaultName = dialog.findViewById(R.id.pairing_dialog_vault);
        if (vault == null) {
            vaultName.setVisibility(View.GONE);
        } else {
            vaultName.setText(activity.getString(R.string.pairing_vault, vault));
        }
        TextView code = dialog.findViewById(R.id.pairing_dialog_fingerprint);
        code.setText(fingerprint);

        dialog.getWindow().setBackgroundDrawableResource(R.drawable.pairing_dialog_surface);
        Button primary = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        primary.setAllCaps(false);
        primary.setBackgroundResource(R.drawable.pairing_dialog_action);
        primary.setTextColor(activity.getColor(R.color.pairing_surface));
        Button cancel = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        if (cancel != null) {
            cancel.setAllCaps(false);
            cancel.setTextColor(activity.getColor(R.color.pairing_accent));
        }
    }
}

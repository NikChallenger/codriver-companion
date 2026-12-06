package dev.codriver.companion;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;


import android.widget.Toast;

import java.util.Collections;
import java.util.TreeSet;

final class VaultRegistration {
    private static final String PREFS = "synthetic-vaults";
    private static final String SAVED = "saved-names";
    private static final int MAX_VAULTS = 64;

    static String[] vaults(Context context) {
        return savedVaults(context).toArray(new String[0]);
    }

    private static TreeSet<String> savedVaults(Context context) {
        var names = new TreeSet<>(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getStringSet(SAVED, Collections.emptySet()));
        names.removeIf(name -> !validName(name));
        return names;
    }

    static boolean validName(String name) {
        return name != null && !name.trim().isEmpty() && name.length() <= 200 &&
                name.chars().noneMatch(c -> Character.isISOControl(c) || c == '/' || c == '\\' ||
                        (c >= 0x202a && c <= 0x202e) || (c >= 0x2066 && c <= 0x2069));
    }

    static void open(Activity activity, String name) {
        if (name == null || savedVaults(activity).contains(name)) {
            openHome(activity);
            return;
        }
        new AlertDialog.Builder(activity)
                .setTitle(R.string.add_vault)
                .setMessage(activity.getString(R.string.add_vault_details, name))
                .setPositiveButton(R.string.add_vault_confirm, (dialog, which) -> {
                    var saved = savedVaults(activity);
                    if (saved.contains(name) || saved.size() < MAX_VAULTS) {
                        saved.add(name);
                        activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet(SAVED, saved).apply();
                        openHome(activity);
                    } else {
                        Toast.makeText(activity, R.string.vault_list_full, Toast.LENGTH_SHORT).show();
                        activity.finish();
                    }
                })
                .setNegativeButton(R.string.open_without_adding, (dialog, which) -> openHome(activity))
                .setOnCancelListener(dialog -> activity.finish())
                .show();
    }

    private static void openHome(Activity activity) {
        var launcher = new Intent(activity, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        activity.startActivity(launcher);
        activity.finish();
    }
}

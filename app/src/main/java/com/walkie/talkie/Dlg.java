package com.walkie.talkie;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;

/** A dialog builder that shows its words in the chosen language. */
final class Dlg extends AlertDialog.Builder {
    Dlg(Context context) {
        super(context);
    }

    private static CharSequence t(CharSequence s) {
        return s == null ? null : L.t(s.toString());
    }

    @Override
    public Dlg setTitle(CharSequence title) {
        super.setTitle(t(title));
        return this;
    }

    @Override
    public Dlg setMessage(CharSequence message) {
        super.setMessage(t(message));
        return this;
    }

    @Override
    public Dlg setPositiveButton(CharSequence text, DialogInterface.OnClickListener listener) {
        super.setPositiveButton(t(text), listener);
        return this;
    }

    @Override
    public Dlg setNegativeButton(CharSequence text, DialogInterface.OnClickListener listener) {
        super.setNegativeButton(t(text), listener);
        return this;
    }

    @Override
    public Dlg setNeutralButton(CharSequence text, DialogInterface.OnClickListener listener) {
        super.setNeutralButton(t(text), listener);
        return this;
    }

    @Override
    public Dlg setItems(CharSequence[] items, DialogInterface.OnClickListener listener) {
        CharSequence[] shown = new CharSequence[items.length];
        for (int i = 0; i < items.length; i++) shown[i] = t(items[i]);
        super.setItems(shown, listener);
        return this;
    }

    @Override
    public Dlg setView(android.view.View view) {
        super.setView(view);
        return this;
    }
}

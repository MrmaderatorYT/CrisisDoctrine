package com.ccs.crisisdoctrine.ui.model;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.ccs.crisisdoctrine.ui.RegionNames;

import java.util.Arrays;

/**
 * A piece of text that is not yet a string: either a resource plus arguments, or a literal.
 *
 * <p>The ViewModel needs to describe what a button says without deciding the words, because the
 * words depend on the current locale and the View is what has a configured {@link Context}. Passing
 * a resolved {@code String} would bake the locale in at construction time, which breaks on a
 * language change; passing a bare {@code @StringRes} cannot express text with arguments, and cannot
 * express text the engine generated at runtime.</p>
 *
 * <p>The literal case is what procedurally generated content will use: an event or dilemma composed
 * at runtime has no resource id. Keeping both cases behind one type means the choice-rendering code
 * does not have to grow a second path when that content arrives.</p>
 *
 * <p>Arguments are run through {@link RegionNames#resolve}, which maps known keys to localized
 * strings and passes anything else through unchanged — the same convention the journal uses, so a
 * region name key and a raw number can sit side by side in one template.</p>
 */
public final class TextRef {

    @StringRes
    private final int resId;
    private final String literal;
    private final boolean literalIsNameKey;
    private final String[] args;

    private TextRef(@StringRes int resId, String literal, boolean literalIsNameKey,
                    String[] args) {
        this.resId = resId;
        this.literal = literal;
        this.literalIsNameKey = literalIsNameKey;
        this.args = args;
    }

    /** Text from a string resource, with optional arguments. */
    public static TextRef res(@StringRes int resId, String... args) {
        return new TextRef(resId, null, false, args == null ? new String[0] : args.clone());
    }

    /** Text that is already final — a generated sentence, a proper noun, a number. */
    public static TextRef literal(@NonNull String text) {
        return new TextRef(0, text, false, new String[0]);
    }

    /**
     * A name key the model already carries, such as {@code region_verhava} or {@code perk_orator}.
     *
     * <p>The engine and the model identify things by key rather than by prose, so this is the
     * common case for anything named. Resolution goes through {@link RegionNames}, which returns
     * the key unchanged when it is unknown — so a procedurally generated name, which has no
     * resource, renders as itself without a special case here.</p>
     */
    public static TextRef nameKey(@NonNull String key) {
        return new TextRef(0, key, true, new String[0]);
    }

    @Nullable
    public static String resolveOrNull(Context context, @Nullable TextRef ref) {
        return ref == null ? null : ref.resolve(context);
    }

    public String resolve(Context context) {
        if (literal != null) {
            return literalIsNameKey ? RegionNames.resolve(context, literal) : literal;
        }
        if (args.length == 0) {
            return context.getString(resId);
        }
        Object[] localized = new Object[args.length];
        for (int i = 0; i < args.length; i++) {
            localized[i] = RegionNames.resolve(context, args[i]);
        }
        try {
            return context.getString(resId, localized);
        } catch (RuntimeException e) {
            // A template/argument mismatch must not take a screen down; show the bare template.
            return context.getString(resId);
        }
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof TextRef)) {
            return false;
        }
        TextRef that = (TextRef) other;
        return resId == that.resId
                && literalIsNameKey == that.literalIsNameKey
                && (literal == null ? that.literal == null : literal.equals(that.literal))
                && Arrays.equals(args, that.args);
    }

    @Override
    public int hashCode() {
        int result = resId;
        result = 31 * result + (literal == null ? 0 : literal.hashCode());
        result = 31 * result + Arrays.hashCode(args);
        result = 31 * result + (literalIsNameKey ? 1 : 0);
        return result;
    }

    @Override
    public String toString() {
        return literal != null ? literal : "res(" + resId + ", " + Arrays.toString(args) + ")";
    }
}

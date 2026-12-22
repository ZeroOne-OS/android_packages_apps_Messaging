/*
 * SPDX-FileCopyrightText: 2026 ZeroOne OS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.messaging.zeroone;

import android.content.Context;
import android.net.Uri;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.android.messaging.R;
import com.android.messaging.datamodel.media.UriImageRequestDescriptor;
import com.android.messaging.ui.AsyncImageView;
import com.android.messaging.ui.ContactIconView;
import com.android.messaging.util.Dates;
import com.android.messaging.util.ImageUtils;
import com.android.messaging.zeroone.ZeroOneMessageFinder.Hit;
import com.android.messaging.zeroone.ZeroOneOtpDetector.SmartAction;

import org.zeroone.support.appstyle.ZeroOnePalette;
import org.zeroone.support.appstyle.ZeroOneUi;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * A list of unlike rows: headings, codes, messages that were found. Each row is made when it comes
 * into sight; the lists are short.
 */
public final class ZeroOneLines extends RecyclerView.Adapter<ZeroOneLines.Holder> {

    static final class Holder extends RecyclerView.ViewHolder {
        Holder(@NonNull FrameLayout view) {
            super(view);
        }
    }

    private final List<Function<Context, View>> mLines = new ArrayList<>();

    /** Prepares {@code list} to show lines. */
    @NonNull
    public static ZeroOneLines on(@NonNull RecyclerView list) {
        ZeroOneLines lines = new ZeroOneLines();
        list.setLayoutManager(new LinearLayoutManager(list.getContext()));
        list.setAdapter(lines);
        return lines;
    }

    public void show(@NonNull List<Function<Context, View>> lines) {
        mLines.clear();
        mLines.addAll(lines);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        FrameLayout frame = new FrameLayout(parent.getContext());
        frame.setLayoutParams(new RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        int side = ZeroOneUi.dp(parent.getContext(), 12f);
        frame.setPadding(side, 0, side, 0);
        return new Holder(frame);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        FrameLayout frame = (FrameLayout) holder.itemView;
        frame.removeAllViews();
        frame.addView(mLines.get(position).apply(frame.getContext()), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    @Override
    public int getItemCount() {
        return mLines.size();
    }

    // What the lines look like

    @NonNull
    public static View heading(@NonNull Context context, @NonNull CharSequence text) {
        TextView view = ZeroOneUi.text(context, text, 14f,
                ZeroOnePalette.textSecondary(context), true);
        view.setPadding(ZeroOneUi.dp(context, 10f), ZeroOneUi.dp(context, 16f),
                ZeroOneUi.dp(context, 10f), ZeroOneUi.dp(context, 8f));
        view.setAccessibilityHeading(true);
        return view;
    }

    /** An empty card; what is added to it goes side by side. */
    @NonNull
    public static LinearLayout card(@NonNull Context context, @Nullable View.OnClickListener open) {
        LinearLayout card = new LinearLayout(context);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(ZeroOneUi.dp(context, 14f), ZeroOneUi.dp(context, 12f),
                ZeroOneUi.dp(context, 14f), ZeroOneUi.dp(context, 12f));
        card.setBackground(ZeroOneMessagingStyleEngine.createConversationCardBackground(
                context, false, false, 24f, 24f));
        if (open != null) {
            card.setOnClickListener(open);
            card.setFocusable(true);
        }
        return card;
    }

    /** Puts a card in its line, with room under it. */
    @NonNull
    public static View spaced(@NonNull View card) {
        FrameLayout frame = new FrameLayout(card.getContext());
        frame.setPadding(0, 0, 0, ZeroOneUi.dp(card.getContext(), 7f));
        frame.addView(card, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return frame;
    }

    @NonNull
    public static View avatar(@NonNull Context context, @Nullable Uri icon) {
        ContactIconView view = new ContactIconView(context, null);
        view.setImageResourceUri(icon);
        view.setImageClickHandlerDisabled(true);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        view.setLayoutParams(new LinearLayout.LayoutParams(
                ZeroOneUi.dp(context, 48f), ZeroOneUi.dp(context, 48f)));
        return view;
    }

    /** Lines of text that take the room that is left in a card. */
    @NonNull
    public static LinearLayout words(@NonNull Context context, @NonNull TextView... lines) {
        LinearLayout words = new LinearLayout(context);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(ZeroOneUi.dp(context, 13f), 0, ZeroOneUi.dp(context, 8f), 0);
        for (TextView line : lines) words.addView(line);
        words.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return words;
    }

    @NonNull
    public static TextView line(@NonNull Context context, @NonNull CharSequence text, float sp,
            int color, boolean bold, int most) {
        TextView view = ZeroOneUi.text(context, text, sp, color, bold);
        view.setMaxLines(most);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    /** A small filled button at the end of a card. */
    @NonNull
    public static TextView pill(@NonNull Context context, @NonNull CharSequence label,
            @Nullable CharSequence description, @NonNull View.OnClickListener listener) {
        TextView pill = ZeroOneUi.text(context, label, 14f,
                ZeroOnePalette.onPrimaryContainer(context), true);
        pill.setGravity(Gravity.CENTER);
        pill.setMinHeight(ZeroOneUi.dp(context, 44f));
        pill.setPadding(ZeroOneUi.dp(context, 16f), 0, ZeroOneUi.dp(context, 16f), 0);
        pill.setBackground(ZeroOneUi.pressable(
                context, ZeroOnePalette.primaryContainer(context), 22f));
        pill.setContentDescription(description);
        pill.setFocusable(true);
        pill.setOnClickListener(listener);
        return pill;
    }

    /** A code that can be copied: large for signing in, with an icon for parcels and bookings. */
    @NonNull
    public static View code(@NonNull Context context, @NonNull Hit hit, @NonNull Runnable open) {
        LinearLayout card = card(context, v -> open.run());
        SmartAction code = hit.code;
        CharSequence when = DateUtils.getRelativeTimeSpanString(hit.time,
                System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS,
                DateUtils.FORMAT_ABBREV_RELATIVE);
        int strong = ZeroOnePalette.textPrimary(context);
        int soft = ZeroOnePalette.textSecondary(context);
        if (code.type == SmartAction.TYPE_OTP) {
            TextView number = line(context, code.code, 25f, strong, true, 1);
            number.setLetterSpacing(0.04f);
            number.setFontFeatureSettings("tnum");
            LinearLayout words = words(context, number, line(context,
                    context.getString(R.string.zo_msg_from_when, hit.name, when), 14f, soft, false, 1));
            words.setPadding(ZeroOneUi.dp(context, 6f), 0, ZeroOneUi.dp(context, 8f), 0);
            card.addView(words);
        } else {
            ImageView icon = new ImageView(context);
            icon.setImageResource(code.type == SmartAction.TYPE_TRACKING
                    ? R.drawable.ic_zo_parcel : R.drawable.ic_zo_booking);
            icon.setScaleType(ImageView.ScaleType.CENTER);
            icon.setImageTintList(android.content.res.ColorStateList.valueOf(strong));
            icon.setBackground(ZeroOneUi.shape(ZeroOnePalette.surfaceHigh(context),
                    ZeroOnePalette.dp(context, 16f)));
            card.addView(icon, new LinearLayout.LayoutParams(
                    ZeroOneUi.dp(context, 48f), ZeroOneUi.dp(context, 48f)));
            card.addView(words(context, line(context, code.code, 17f, strong, true, 1),
                    line(context, context.getString(R.string.zo_msg_from_when, hit.name, when),
                            14f, soft, false, 1)));
        }
        card.addView(pill(context, context.getString(R.string.zo_msg_copy),
                context.getString(R.string.zo_msg_copy_otp_action, code.code),
                v -> ZeroOneOtpDetector.copySmartCodeToClipboard(context, code)));
        return spaced(card);
    }

    /** A message that was found, with the words marked. */
    @NonNull
    public static View message(@NonNull Context context, @NonNull Hit hit, @NonNull String words,
            @NonNull Runnable open) {
        LinearLayout card = card(context, v -> open.run());
        card.addView(avatar(context, hit.icon));
        CharSequence text = hit.picture != null && TextUtils.isEmpty(hit.text)
                ? context.getString(R.string.conversation_list_snippet_picture)
                : marked(context, around(hit.text, words), words);
        if (hit.outgoing) {
            text = new SpannableStringBuilder(TextUtils.expandTemplate(
                    context.getString(R.string.zo_msg_you_wrote).replace("%1$s", "^1"), text));
        }
        card.addView(words(context,
                line(context, marked(context, hit.name, words), 17f,
                        ZeroOnePalette.textPrimary(context), true, 1),
                line(context, text, 14.5f, ZeroOnePalette.textSecondary(context), false, 2)));
        if (hit.picture != null) {
            int size = ZeroOneUi.dp(context, 56f);
            AsyncImageView picture = new AsyncImageView(context, null);
            picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
            ZeroOneUi.round(picture, 14f);
            picture.setImageResourceId(new UriImageRequestDescriptor(hit.picture, size, size,
                    true, false, false, ImageUtils.DEFAULT_CIRCLE_BACKGROUND_COLOR,
                    ImageUtils.DEFAULT_CIRCLE_STROKE_COLOR));
            card.addView(picture, new LinearLayout.LayoutParams(size, size));
        } else {
            card.addView(line(context, Dates.getConversationTimeString(hit.time), 13f,
                    ZeroOnePalette.textSecondary(context), false, 1));
        }
        return spaced(card);
    }

    /** The part of a long message where the words are. */
    @NonNull
    private static String around(@NonNull String text, @NonNull String words) {
        String flat = text.replace('\n', ' ');
        int at = TextUtils.isEmpty(words) ? -1 : find(flat, words, 0);
        if (at <= 40) return flat;
        int start = flat.lastIndexOf(' ', at - 24);
        return "…" + flat.substring(start < 0 ? at - 24 : start + 1);
    }

    @NonNull
    private static CharSequence marked(@NonNull Context context, @NonNull String text,
            @NonNull String words) {
        if (TextUtils.isEmpty(words)) return text;
        SpannableStringBuilder marked = new SpannableStringBuilder(text);
        for (int at = find(text, words, 0); at >= 0; at = find(text, words, at + words.length())) {
            marked.setSpan(new ForegroundColorSpan(ZeroOnePalette.primary(context)),
                    at, at + words.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            marked.setSpan(new StyleSpan(android.graphics.Typeface.BOLD),
                    at, at + words.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return marked;
    }

    private static int find(@NonNull String text, @NonNull String words, int from) {
        for (int i = from; i + words.length() <= text.length(); i++) {
            if (text.regionMatches(true, i, words, 0, words.length())) return i;
        }
        return -1;
    }

    /** All codes under their headings. */
    @NonNull
    public static List<Function<Context, View>> codes(@NonNull Context context,
            @NonNull List<Hit> hits, @NonNull java.util.function.Consumer<Hit> open) {
        List<Function<Context, View>> lines = new ArrayList<>();
        int[] types = {SmartAction.TYPE_OTP, SmartAction.TYPE_TRACKING, SmartAction.TYPE_BOOKING};
        int[] names = {R.string.zo_msg_codes_sign_in, R.string.zo_msg_codes_parcels,
                R.string.zo_msg_codes_bookings};
        for (int i = 0; i < types.length; i++) {
            boolean first = true;
            for (Hit hit : hits) {
                if (hit.code.type != types[i]) continue;
                if (first) {
                    String name = context.getString(names[i]);
                    lines.add(c -> heading(c, name));
                    first = false;
                }
                lines.add(c -> code(c, hit, () -> open.accept(hit)));
            }
        }
        return lines;
    }
}

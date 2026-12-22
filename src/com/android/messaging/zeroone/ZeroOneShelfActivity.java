/*
 * SPDX-FileCopyrightText: 2026 ZeroOne OS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.messaging.zeroone;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.database.ContentObserver;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.android.messaging.R;
import com.android.messaging.datamodel.DatabaseHelper.ParticipantColumns;
import com.android.messaging.datamodel.MessagingContentProvider;
import com.android.messaging.datamodel.action.DeleteConversationAction;
import com.android.messaging.datamodel.data.ConversationListData;
import com.android.messaging.datamodel.data.ConversationListItemData;
import com.android.messaging.ui.UIIntents;
import com.android.messaging.util.AvatarUriUtil;
import com.android.messaging.util.Dates;
import com.android.messaging.util.PhoneUtils;
import com.android.messaging.util.UiUtils;
import com.android.messaging.zeroone.ZeroOneMessagingPrefs.ScheduledSms;
import com.android.messaging.zeroone.ZeroOneMessagingPrefs.StarredMessage;

import org.zeroone.support.appstyle.ZeroOnePalette;
import org.zeroone.support.appstyle.ZeroOneUi;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/** The lists beside the inbox: suspected spam, starred messages, and messages to be sent later. */
public class ZeroOneShelfActivity extends AppCompatActivity {

    public static final int SPAM = 0;
    public static final int STARRED = 1;
    public static final int SCHEDULED = 2;

    private static final String EXTRA_KIND = "kind";

    /** A chat that looks like spam. */
    private static final class Suspect {
        String conversationId;
        long timestamp;
        String name;
        String text;
        CharSequence reason;
    }

    private final ContentObserver mObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
        @Override
        public void onChange(boolean selfChange) {
            reload();
        }
    };

    private int mKind;
    private ZeroOneLines mLines;
    private FrameLayout mEmpty;
    private TextView mAction;
    private List<Suspect> mSuspects = new ArrayList<>();

    @NonNull
    public static Intent intent(@NonNull Context context, int kind) {
        return new Intent(context, ZeroOneShelfActivity.class).putExtra(EXTRA_KIND, kind);
    }

    @Override
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        if (UiUtils.redirectToPermissionCheckIfNeeded(this)) return;
        mKind = getIntent().getIntExtra(EXTRA_KIND, SPAM);
        int title = mKind == SPAM ? R.string.zo_msg_filter_spam
                : mKind == STARRED ? R.string.zo_msg_starred_title : R.string.zo_msg_scheduled_title;
        setTitle(title);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(ZeroOneMessagingStyleEngine.createCanvasBackground(this));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(14), dp(10), dp(14), dp(10));
        ImageView back = ZeroOneUi.iconButton(this, R.drawable.ic_zo_back,
                getString(R.string.zo_msg_back), ZeroOnePalette.surfaceMid(this),
                ZeroOnePalette.textPrimary(this));
        back.setOnClickListener(v -> finish());
        header.addView(back);
        TextView name = ZeroOneUi.text(this, getString(title), 24f,
                ZeroOnePalette.textPrimary(this), true);
        name.setPadding(dp(14), 0, dp(8), 0);
        name.setAccessibilityHeading(true);
        header.addView(name, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        mAction = ZeroOneLines.pill(this, getString(R.string.zo_msg_delete_all), null,
                v -> confirmDeleteAll());
        mAction.setVisibility(View.GONE);
        header.addView(mAction);
        root.addView(header);

        FrameLayout page = new FrameLayout(this);
        RecyclerView list = new RecyclerView(this);
        list.setClipToPadding(false);
        list.setPadding(0, dp(4), 0, dp(24));
        mLines = ZeroOneLines.on(list);
        page.addView(list);
        mEmpty = new FrameLayout(this);
        mEmpty.setVisibility(View.GONE);
        page.addView(mEmpty);
        root.addView(page, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, 0);
            list.setPadding(0, dp(4), 0, dp(24) + bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
        setContentView(root);
        ZeroOneMessagingStyleEngine.applyActivityChrome(this);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (mLines == null) return;
        if (mKind == SPAM) {
            getContentResolver().registerContentObserver(
                    MessagingContentProvider.CONVERSATIONS_URI, true, mObserver);
        }
        reload();
    }

    @Override
    protected void onStop() {
        super.onStop();
        getContentResolver().unregisterContentObserver(mObserver);
    }

    private void reload() {
        if (mKind == SPAM) {
            Context app = getApplicationContext();
            ZeroOneMessageFinder.run(() -> findSuspects(app), found -> {
                if (isDestroyed() || found == null) return;
                mSuspects = found;
                List<Function<Context, View>> lines = new ArrayList<>();
                for (Suspect suspect : found) lines.add(c -> suspectLine(suspect));
                show(lines, R.drawable.ic_zo_shield, R.string.zo_msg_spam_none,
                        R.string.zo_msg_spam_none_text);
                mAction.setVisibility(found.isEmpty() ? View.GONE : View.VISIBLE);
            });
        } else if (mKind == STARRED) {
            List<Function<Context, View>> lines = new ArrayList<>();
            for (StarredMessage message : ZeroOneMessagingPrefs.getStarredMessages(this)) {
                lines.add(c -> starredLine(message));
            }
            show(lines, R.drawable.ic_zo_star, R.string.zo_msg_starred_none,
                    R.string.zo_msg_starred_none_text);
        } else {
            List<ScheduledSms> messages = ZeroOneMessagingPrefs.getScheduledSmsList(this);
            messages.sort((a, b) -> Long.compare(a.triggerAtMs, b.triggerAtMs));
            List<Function<Context, View>> lines = new ArrayList<>();
            for (ScheduledSms message : messages) lines.add(c -> scheduledLine(message));
            show(lines, R.drawable.ic_zo_schedule, R.string.zo_msg_scheduled_empty,
                    R.string.zo_msg_scheduled_none_text);
        }
    }

    private void show(List<Function<Context, View>> lines, int icon, int title, int text) {
        mLines.show(lines);
        mEmpty.removeAllViews();
        mEmpty.setVisibility(lines.isEmpty() ? View.VISIBLE : View.GONE);
        if (lines.isEmpty()) {
            mEmpty.addView(ZeroOneUi.empty(this, icon, getString(title), getString(text), null,
                    null));
        }
    }

    // Spam

    @NonNull
    private static List<Suspect> findSuspects(@NonNull Context context) {
        List<Suspect> found = new ArrayList<>();
        Set<String> blocked = new HashSet<>();
        try (Cursor c = context.getContentResolver().query(
                MessagingContentProvider.PARTICIPANTS_URI,
                new String[] {ParticipantColumns.NORMALIZED_DESTINATION},
                ParticipantColumns.BLOCKED + "=1", null, null)) {
            while (c != null && c.moveToNext()) blocked.add(c.getString(0));
        }
        Set<String> hidden = ZeroOneMessagingPrefs.getLockedConversationIds(context);
        ZeroOneSpam spam = new ZeroOneSpam(context);
        ConversationListItemData item = new ConversationListItemData();
        try (Cursor c = context.getContentResolver().query(
                MessagingContentProvider.CONVERSATIONS_URI, ConversationListItemData.PROJECTION,
                null, null, ConversationListData.SORT_ORDER)) {
            while (c != null && c.moveToNext()) {
                item.bind(c);
                if (hidden.contains(item.getConversationId())) continue;
                String number = item.getOtherParticipantNormalizedDestination();
                CharSequence reason = number != null && blocked.contains(number)
                        ? context.getString(R.string.zo_msg_spam_blocked) : spam.reason(item);
                if (reason == null) continue;
                Suspect suspect = new Suspect();
                suspect.conversationId = item.getConversationId();
                suspect.timestamp = item.getTimestamp();
                suspect.name = item.getName();
                suspect.text = item.getSnippetText() == null ? "" : item.getSnippetText();
                suspect.reason = reason;
                found.add(suspect);
            }
        }
        return found;
    }

    private View suspectLine(@NonNull Suspect suspect) {
        LinearLayout card = ZeroOneLines.card(this, v -> UIIntents.get().launchConversationActivity(
                this, suspect.conversationId, null));
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_zo_shield);
        icon.setScaleType(ImageView.ScaleType.CENTER);
        icon.setImageTintList(ColorStateList.valueOf(ZeroOnePalette.danger(this)));
        icon.setBackground(ZeroOneUi.shape(ZeroOnePalette.dangerContainer(this), dp(16)));
        card.addView(icon, new LinearLayout.LayoutParams(dp(48), dp(48)));
        card.addView(ZeroOneLines.words(this,
                ZeroOneLines.line(this, suspect.name, 17f, ZeroOnePalette.textPrimary(this), true, 1),
                ZeroOneLines.line(this, suspect.text, 14.5f,
                        ZeroOnePalette.textSecondary(this), false, 1),
                ZeroOneLines.line(this, suspect.reason, 14f, ZeroOnePalette.danger(this), false, 2)));
        return ZeroOneLines.spaced(card);
    }

    private void confirmDeleteAll() {
        if (!PhoneUtils.getDefault().isDefaultSmsApp()) {
            Toast.makeText(this, R.string.requires_default_sms_app, Toast.LENGTH_SHORT).show();
            return;
        }
        List<Suspect> doomed = new ArrayList<>(mSuspects);
        new AlertDialog.Builder(this)
                .setTitle(R.string.zo_msg_delete_all_title)
                .setMessage(getString(R.string.zo_msg_delete_all_text, doomed.size()))
                .setPositiveButton(R.string.action_delete, (dialog, which) -> {
                    for (Suspect suspect : doomed) {
                        DeleteConversationAction.deleteConversation(
                                suspect.conversationId, suspect.timestamp);
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    // Starred

    private View starredLine(@NonNull StarredMessage message) {
        LinearLayout card = ZeroOneLines.card(this, v -> {
            if (!TextUtils.isEmpty(message.conversationId)) {
                UIIntents.get().launchConversationActivity(this, message.conversationId, null);
            }
        });
        card.setOrientation(LinearLayout.VERTICAL);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        String sender = TextUtils.isEmpty(message.sender)
                ? getString(R.string.zo_msg_header_title) : message.sender;
        top.addView(ZeroOneLines.line(this, sender, 16f, ZeroOnePalette.textPrimary(this), true, 1),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (message.timestampMs > 0) {
            top.addView(ZeroOneLines.line(this,
                    Dates.getConversationTimeString(message.timestampMs), 13f,
                    ZeroOnePalette.textSecondary(this), false, 1));
        }
        ImageView unstar = ZeroOneUi.iconButton(this, R.drawable.ic_zo_star,
                getString(R.string.zo_msg_unstar), Color.TRANSPARENT, ZeroOnePalette.primary(this));
        unstar.setOnClickListener(v -> {
            ZeroOneMessagingPrefs.removeStarredMessage(this, message.messageId);
            reload();
        });
        top.addView(unstar);
        card.addView(top, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView text = ZeroOneUi.text(this, message.text, 15.5f,
                ZeroOnePalette.textPrimary(this), false);
        text.setPadding(0, 0, 0, dp(2));
        text.setTextIsSelectable(false);
        card.addView(text, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return ZeroOneLines.spaced(card);
    }

    // Scheduled

    private View scheduledLine(@NonNull ScheduledSms message) {
        LinearLayout card = ZeroOneLines.card(this, null);
        card.setOrientation(LinearLayout.VERTICAL);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        Uri icon = AvatarUriUtil.createAvatarUri(
                null, message.recipientName, message.recipient, null);
        top.addView(ZeroOneLines.avatar(this, icon));
        top.addView(ZeroOneLines.words(this,
                ZeroOneLines.line(this, message.recipientName, 17f,
                        ZeroOnePalette.textPrimary(this), true, 1),
                ZeroOneLines.line(this, message.text, 14.5f,
                        ZeroOnePalette.textSecondary(this), false, 4)));
        LinearLayout.LayoutParams wide = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        card.addView(top, wide);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setPadding(0, dp(10), 0, 0);
        TextView when = ZeroOneUi.button(this,
                ZeroOneTimePicker.label(this, message.triggerAtMs), false);
        when.setContentDescription(getString(R.string.zo_msg_scheduled_change, when.getText()));
        when.setPadding(dp(8), dp(6), dp(8), dp(6));
        when.setOnClickListener(v -> ZeroOneTimePicker.pick(this, message.triggerAtMs, time -> {
            ZeroOneScheduledSmsManager.cancelScheduledSms(this, message.id);
            ZeroOneScheduledSmsManager.scheduleSms(this, message.recipient, message.recipientName,
                    message.subId, message.text, time);
            reload();
        }));
        TextView cancel = ZeroOneUi.button(this, getString(android.R.string.cancel), false);
        cancel.setPadding(dp(8), dp(6), dp(8), dp(6));
        cancel.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setMessage(getString(R.string.zo_msg_scheduled_cancel_confirm,
                        message.recipientName))
                .setPositiveButton(R.string.zo_msg_scheduled_cancel_yes, (dialog, which) -> {
                    ZeroOneScheduledSmsManager.cancelScheduledSms(this, message.id);
                    reload();
                })
                .setNegativeButton(R.string.zo_msg_scheduled_cancel_no, null)
                .show());
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        half.setMarginEnd(dp(8));
        buttons.addView(when, half);
        buttons.addView(cancel, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(buttons, wide);
        return ZeroOneLines.spaced(card);
    }

    private int dp(float value) {
        return ZeroOneUi.dp(this, value);
    }
}

/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.messaging.zeroone;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.android.messaging.R;
import com.android.messaging.ui.UIIntents;
import com.android.messaging.zeroone.ZeroOneMessagingPrefs.StarredMessage;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Dual-variant M3 Expressive / Soft Depth screen listing all starred/bookmarked SMS messages.
 */
public class ZeroOneStarredMessagesActivity extends AppCompatActivity {

    private final List<StarredMessage> mItems = new ArrayList<>();
    private StarredAdapter mAdapter;
    private TextView mEmptyView;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.zeroone_starred_activity);

        View root = findViewById(R.id.zo_starred_root);
        root.setBackground(ZeroOneMessagingStyleEngine.createCanvasBackground(this));
        getWindow().setStatusBarColor(ZeroOneMessagingStyleEngine.getCanvasColor(this));
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(v.getPaddingLeft(), bars.top, v.getPaddingRight(), bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });

        Toolbar toolbar = findViewById(R.id.zo_starred_toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle(R.string.zo_msg_starred_title);
        }
        toolbar.setTitleTextColor(ZeroOneMessagingStyleEngine.getTextPrimary(this));
        toolbar.setNavigationOnClickListener(v -> finish());

        mEmptyView = findViewById(R.id.zo_starred_empty);
        mEmptyView.setTextColor(ZeroOneMessagingStyleEngine.getTextSecondary(this));

        RecyclerView rv = findViewById(R.id.zo_starred_list);
        rv.setLayoutManager(new LinearLayoutManager(this));
        mAdapter = new StarredAdapter();
        rv.setAdapter(mAdapter);

        reload();
    }

    private void reload() {
        mItems.clear();
        mItems.addAll(ZeroOneMessagingPrefs.getStarredMessages(this));
        mEmptyView.setVisibility(mItems.isEmpty() ? View.VISIBLE : View.GONE);
        mAdapter.notifyDataSetChanged();
    }

    private final class StarredAdapter extends RecyclerView.Adapter<StarredAdapter.Holder> {

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.zeroone_starred_item, parent, false);
            return new Holder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            StarredMessage item = mItems.get(position);
            Context ctx = ZeroOneStarredMessagesActivity.this;
            h.card.setBackground(
                    ZeroOneMessagingStyleEngine.createConversationCardBackground(
                            ctx, false, false, 22f, 22f));
            h.card.setElevation(
                    ZeroOneMessagingStyleEngine.dp(
                            ctx, ZeroOneMessagingStyleEngine.isSoftDepth(ctx) ? 2.5f : 0f));
            h.sender.setText(TextUtils.isEmpty(item.sender)
                    ? getString(R.string.zo_msg_header_title) : item.sender);
            h.sender.setTextColor(ZeroOneMessagingStyleEngine.getTextPrimary(ctx));
            h.date.setText(item.timestampMs > 0
                    ? DateFormat.getMediumDateFormat(ctx).format(new Date(item.timestampMs))
                    : "");
            h.date.setTextColor(ZeroOneMessagingStyleEngine.getTextSecondary(ctx));
            h.text.setText(item.text);
            h.text.setTextColor(ZeroOneMessagingStyleEngine.getTextPrimary(ctx));

            h.copyBtn.setBackground(
                    ZeroOneMessagingStyleEngine.createHeaderPillBackground(ctx, true));
            h.copyBtn.setTextColor(ZeroOneMessagingStyleEngine.getOnPrimaryContainer(ctx));
            h.copyBtn.setOnClickListener(v -> {
                ZeroOneMessagingStyleEngine.animateBounce(v);
                ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("Message", item.text));
                    Toast.makeText(ctx, R.string.zo_msg_copied, Toast.LENGTH_SHORT).show();
                }
            });

            h.unstarBtn.setBackground(
                    ZeroOneMessagingStyleEngine.createHeaderPillBackground(ctx, false));
            h.unstarBtn.setTextColor(ZeroOneMessagingStyleEngine.getTextSecondary(ctx));
            h.unstarBtn.setOnClickListener(v -> {
                ZeroOneMessagingStyleEngine.animateBounce(v);
                ZeroOneMessagingPrefs.removeStarredMessage(ctx, item.messageId);
                reload();
            });

            h.card.setOnClickListener(v -> {
                if (!TextUtils.isEmpty(item.conversationId)) {
                    UIIntents.get().launchConversationActivity(ctx, item.conversationId, null);
                }
            });
        }

        @Override
        public int getItemCount() {
            return mItems.size();
        }

        final class Holder extends RecyclerView.ViewHolder {
            final View card;
            final TextView sender;
            final TextView date;
            final TextView text;
            final TextView copyBtn;
            final TextView unstarBtn;

            Holder(@NonNull View itemView) {
                super(itemView);
                card = itemView.findViewById(R.id.zo_starred_card);
                sender = itemView.findViewById(R.id.zo_starred_sender);
                date = itemView.findViewById(R.id.zo_starred_date);
                text = itemView.findViewById(R.id.zo_starred_text);
                copyBtn = itemView.findViewById(R.id.zo_starred_copy_btn);
                unstarBtn = itemView.findViewById(R.id.zo_starred_unstar_btn);
            }
        }
    }
}

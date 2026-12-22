/*
 * Copyright (C) 2015 The Android Open Source Project
 * Copyright (C) 2024 The LineageOS Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.android.messaging.ui.conversationlist;

import static com.android.messaging.util.ChangeDefaultSmsAppHelper.REQUEST_SET_DEFAULT_SMS_APP;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.Resources;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.messaging.R;
import com.android.messaging.datamodel.action.DeleteConversationAction;
import com.android.messaging.datamodel.action.MarkAsReadAction;
import com.android.messaging.datamodel.action.MarkAsUnreadAction;
import com.android.messaging.datamodel.action.UpdateConversationArchiveStatusAction;
import com.android.messaging.datamodel.action.UpdateDestinationBlockedAction;
import com.android.messaging.datamodel.data.ConversationListData;
import com.android.messaging.datamodel.data.ConversationListItemData;
import com.android.messaging.ui.BugleActionBarActivity;
import com.android.messaging.ui.SnackBar;
import com.android.messaging.ui.SnackBarInteraction;
import com.android.messaging.ui.UIIntents;
import com.android.messaging.ui.contact.AddContactsConfirmationDialog;
import com.android.messaging.ui.conversationlist.ConversationListFragment.ConversationListFragmentHost;
import com.android.messaging.ui.conversationlist.ConversationListFragment.SelectionActions;
import com.android.messaging.util.ChangeDefaultSmsAppHelper;
import com.android.messaging.util.PhoneUtils;
import com.android.messaging.util.UiUtils;
import com.android.messaging.zeroone.ZeroOneMessagingPrefs;

import java.util.List;

/**
 * Base class for many Conversation List activities. This will handle the common actions of multi
 * select and common launching of intents.
 */
public abstract class AbstractConversationListActivity extends BugleActionBarActivity
    implements ConversationListFragmentHost, SelectionActions {

    protected ConversationListFragment mConversationListFragment;

    /** The chosen chats, or null when nothing is being chosen. */
    private ConversationSelection mSelection;

    private ChangeDefaultSmsAppHelper mChangeDefaultSmsAppHelper;

    private final ActivityResultLauncher<Intent> mLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == Activity.RESULT_OK) {
                    if (mChangeDefaultSmsAppHelper == null) {
                        mChangeDefaultSmsAppHelper = new ChangeDefaultSmsAppHelper();
                    }
                    mChangeDefaultSmsAppHelper.handleChangeDefaultSmsResult(
                            REQUEST_SET_DEFAULT_SMS_APP, result.getResultCode(), null);
                }
            });

    @Override
    public void onBackPressed() {
        if (mSelection != null) {
            onSelectionClosed();
        } else if (mConversationListFragment == null || !mConversationListFragment.onBack()) {
            super.onBackPressed();
        }
    }

    @Nullable
    @Override
    public ConversationSelection getSelection() {
        return mSelection;
    }

    @Override
    public SelectionActions getSelectionActions() {
        return this;
    }

    @Override
    public boolean isSelectionMode() {
        return mSelection != null;
    }

    @Override
    public void onSelectionClosed() {
        mSelection = null;
        mConversationListFragment.updateUi();
    }

    @Override
    public void onSelectionChanged() {
        if (mSelection != null && mSelection.size() == 0) {
            mSelection = null;
        }
        mConversationListFragment.updateUi();
    }

    @Override
    public void onDeleteSelected() {
        if (!PhoneUtils.getDefault().isDefaultSmsApp()) {
            // TODO: figure out a good way to combine this with the implementation in
            // ConversationFragment doing similar things
            final Activity activity = this;
            UiUtils.showSnackBarWithCustomAction(this,
                    getWindow().getDecorView().getRootView(),
                    getString(R.string.requires_default_sms_app),
                    SnackBar.Action.createCustomAction(() -> {
                        final Intent intent =
                                UIIntents.get().getChangeDefaultSmsAppIntent(activity);
                        mLauncher.launch(intent);
                    },
                        getString(R.string.requires_default_sms_change_button)),
                    null /* interactions */,
                    placement());
            return;
        }

        final List<ConversationSelection.Chat> chats = mSelection.chats();
        new AlertDialog.Builder(this, R.style.AlertDialogTheme)
                .setTitle(getResources().getQuantityString(
                        R.plurals.delete_conversations_confirmation_dialog_title,
                        chats.size()))
                .setPositiveButton(R.string.delete_conversation_confirmation_button,
                        (dialog, button) -> {
                            for (final ConversationSelection.Chat chat : chats) {
                                DeleteConversationAction.deleteConversation(
                                        chat.conversationId, chat.timestamp);
                            }
                            onSelectionClosed();
                        })
                .setNegativeButton(R.string.delete_conversation_decline_button, null)
                .show();
    }

    @Override
    public void onArchiveSelected(final boolean archive) {
        final List<ConversationSelection.Chat> chats = mSelection.chats();
        setArchived(chats, archive);
        onSelectionClosed();
        showUndo(getString(archive
                        ? R.string.archived_toast_message : R.string.unarchived_toast_message,
                chats.size()), () -> setArchived(chats, !archive));
    }

    private static void setArchived(final List<ConversationSelection.Chat> chats,
            final boolean archive) {
        for (final ConversationSelection.Chat chat : chats) {
            if (archive) {
                UpdateConversationArchiveStatusAction.archiveConversation(chat.conversationId);
            } else {
                UpdateConversationArchiveStatusAction.unarchiveConversation(chat.conversationId);
            }
        }
    }

    @Override
    public void onMarkSelectedRead(final boolean read) {
        for (final ConversationSelection.Chat chat : mSelection.chats()) {
            if (read) {
                MarkAsReadAction.markAsRead(chat.conversationId);
            } else {
                MarkAsUnreadAction.markAsUnread(chat.conversationId);
            }
        }
        onSelectionClosed();
    }

    @Override
    public void onPinSelected() {
        final List<ConversationSelection.Chat> chats = mSelection.chats();
        boolean pin = false;
        for (final ConversationSelection.Chat chat : chats) {
            pin |= !ZeroOneMessagingPrefs.isConversationPinned(this, chat.conversationId);
        }
        for (final ConversationSelection.Chat chat : chats) {
            if (ZeroOneMessagingPrefs.isConversationPinned(this, chat.conversationId) != pin) {
                ZeroOneMessagingPrefs.toggleConversationPinned(this, chat.conversationId);
            }
        }
        mSelection = null;
        mConversationListFragment.onPlacesChanged();
    }

    @Override
    public void onMoveSelectedToVault(final boolean hide) {
        final List<ConversationSelection.Chat> chats = mSelection.chats();
        setHidden(chats, hide);
        mSelection = null;
        mConversationListFragment.onPlacesChanged();
        showUndo(getString(hide
                ? R.string.zo_msg_moved_to_vault : R.string.zo_msg_removed_from_vault), () -> {
            setHidden(chats, !hide);
            mConversationListFragment.onPlacesChanged();
        });
    }

    private void setHidden(final List<ConversationSelection.Chat> chats, final boolean hide) {
        for (final ConversationSelection.Chat chat : chats) {
            if (ZeroOneMessagingPrefs.isConversationLocked(this, chat.conversationId) != hide) {
                ZeroOneMessagingPrefs.toggleConversationLocked(this, chat.conversationId);
            }
        }
    }

    private void showUndo(final String message, final Runnable undo) {
        UiUtils.showSnackBarWithCustomAction(this, getWindow().getDecorView().getRootView(),
                message, SnackBar.Action.createUndoAction(undo), null /* interactions */,
                placement());
    }

    @Nullable
    private SnackBar.Placement placement() {
        final View anchor = mConversationListFragment.getSnackBarAnchor();
        return anchor == null ? null : SnackBar.Placement.above(anchor);
    }

    @Override
    public void onAddSelectedContact() {
        final ConversationSelection.Chat chat = mSelection.single();
        if (chat == null) return;
        final Uri avatarUri = chat.icon == null ? null : Uri.parse(chat.icon);
        new AddContactsConfirmationDialog(this, avatarUri, chat.number).show();
        onSelectionClosed();
    }

    @Override
    public void onBlockSelected() {
        final ConversationSelection.Chat chat = mSelection.single();
        if (chat == null) return;
        final Resources res = getResources();
        new AlertDialog.Builder(this, R.style.AlertDialogTheme)
                .setTitle(res.getString(R.string.block_confirmation_title, chat.number))
                .setMessage(res.getString(R.string.block_confirmation_message))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (arg0, arg1) -> {
                    final Context context = AbstractConversationListActivity.this;
                    final View listView = findViewById(android.R.id.list);
                    final List<SnackBarInteraction> interactions =
                            mConversationListFragment.getSnackBarInteractions();
                    final UpdateDestinationBlockedAction.UpdateDestinationBlockedActionListener
                            undoListener =
                                    new UpdateDestinationBlockedActionSnackBar(
                                            context, listView, null /* undoRunnable */,
                                            interactions);
                    final Runnable undoRunnable = () ->
                            UpdateDestinationBlockedAction.updateDestinationBlocked(
                                    chat.number, false, chat.conversationId, undoListener);
                    final UpdateDestinationBlockedAction.UpdateDestinationBlockedActionListener
                          listener = new UpdateDestinationBlockedActionSnackBar(
                                  context, listView, undoRunnable, interactions);
                    UpdateDestinationBlockedAction.updateDestinationBlocked(
                            chat.number, true, chat.conversationId, listener);
                    onSelectionClosed();
                })
                .create()
                .show();
    }

    @Override
    public void onConversationClick(final ConversationListData listData,
                                    final ConversationListItemData conversationListItemData,
                                    final boolean isLongClick,
                                    final ConversationListItemView conversationView) {
        if (isLongClick && mSelection == null) {
            mSelection = new ConversationSelection();
        }

        if (mSelection != null) {
            mSelection.toggle(conversationListItemData);
            onSelectionChanged();
        } else {
            final String conversationId = conversationListItemData.getConversationId();
            Bundle sceneTransitionAnimationOptions = null;
            boolean hasCustomTransitions = false;

            UIIntents.get().launchConversationActivity(
                    this, conversationId, null,
                    sceneTransitionAnimationOptions,
                    hasCustomTransitions);
        }
    }

    @Override
    public void onCreateConversationClick() {
        UIIntents.get().launchCreateNewConversationActivity(this, null);
    }


    @Override
    public boolean isConversationSelected(final String conversationId) {
        return mSelection != null && mSelection.contains(conversationId);
    }

    private static class UpdateDestinationBlockedActionSnackBar
            implements UpdateDestinationBlockedAction.UpdateDestinationBlockedActionListener {
        private final Context mContext;
        private final View mParentView;
        private final Runnable mUndoRunnable;
        private final List<SnackBarInteraction> mInteractions;

        UpdateDestinationBlockedActionSnackBar(final Context context,
                @NonNull final View parentView, @Nullable final Runnable undoRunnable,
                @Nullable List<SnackBarInteraction> interactions) {
            mContext = context;
            mParentView = parentView;
            mUndoRunnable = undoRunnable;
            mInteractions = interactions;
        }

        @Override
        public void onUpdateDestinationBlockedAction(
            final UpdateDestinationBlockedAction action,
            final boolean success, final boolean block,
            final String destination) {
            if (success) {
                final int messageId = block ? R.string.blocked_toast_message
                        : R.string.unblocked_toast_message;
                final String message = mContext.getResources().getString(messageId, 1);
                UiUtils.showSnackBar(mContext, mParentView, message, mUndoRunnable,
                        SnackBar.Action.SNACK_BAR_UNDO, mInteractions);
            }
        }
    }
}

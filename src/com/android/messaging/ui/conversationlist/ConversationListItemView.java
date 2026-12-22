/*
 * Copyright (C) 2015 The Android Open Source Project
 * Copyright (C) 2024-2025 The LineageOS Project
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

import android.animation.ObjectAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.database.Cursor;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.support.v7.mms.pdu.ContentType;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.View;
import android.view.View.OnClickListener;
import android.view.View.OnLayoutChangeListener;
import android.view.View.OnLongClickListener;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.core.text.BidiFormatter;
import androidx.core.text.TextDirectionHeuristicsCompat;

import com.android.messaging.Factory;
import com.android.messaging.R;
import com.android.messaging.datamodel.MessagingContentProvider;
import com.android.messaging.datamodel.action.MarkAsReadAction;
import com.android.messaging.datamodel.action.MarkAsUnreadAction;
import com.android.messaging.datamodel.action.UpdateConversationArchiveStatusAction;
import com.android.messaging.datamodel.data.ConversationListItemData;
import com.android.messaging.datamodel.data.MessageData;
import com.android.messaging.datamodel.media.UriImageRequestDescriptor;
import com.android.messaging.sms.MmsUtils;
import com.android.messaging.ui.AsyncImageView;
import com.android.messaging.ui.AudioAttachmentView;
import com.android.messaging.ui.ContactIconView;
import com.android.messaging.ui.SnackBar;
import com.android.messaging.ui.SnackBarInteraction;
import com.android.messaging.util.Assert;
import com.android.messaging.util.ImageUtils;
import com.android.messaging.util.PhoneUtils;
import com.android.messaging.util.Typefaces;
import com.android.messaging.util.UiUtils;
import com.android.messaging.util.UriUtil;
import com.android.messaging.zeroone.ZeroOneMessagingPrefs;
import com.android.messaging.zeroone.ZeroOneMessagingStyleEngine;
import com.android.messaging.zeroone.ZeroOneOtpDetector;

import org.lineageos.messaging.util.PrefsUtils;
import org.zeroone.support.appstyle.ZeroOneUi;

import java.util.List;

/**
 * The view for a single entry in a conversation list.
 */
public class ConversationListItemView extends FrameLayout implements OnClickListener,
        OnLongClickListener, OnLayoutChangeListener {
    static final int SNIPPET_LINE_COUNT = 1;
    private int mListItemReadColor;
    private int mListItemUnreadColor;
    private Typeface mListItemReadTypeface;
    private Typeface mListItemUnreadTypeface;
    private static String sPlusOneString;
    private static String sPlusNString;

    public interface HostInterface {
        boolean isConversationSelected(final String conversationId);
        void onConversationClicked(final ConversationListItemData conversationListItemData,
                boolean isLongClick, final ConversationListItemView conversationView);
        boolean isSwipeAnimatable();
        List<SnackBarInteraction> getSnackBarInteractions();
        void startFullScreenPhotoViewer(final Uri initialPhoto, final Rect initialPhotoBounds,
                final Uri photosUri);
        void startFullScreenVideoViewer(final Uri videoUri);
        boolean isSelectionMode();
        /** What the undo bar has to stay above, or null for the bottom of the screen. */
        View getSnackBarAnchor();
    }

    private final OnClickListener fullScreenPreviewClickListener = new OnClickListener() {
        @Override
        public void onClick(final View v) {
            final String previewType = mData.getShowDraft() ?
                    mData.getDraftPreviewContentType() : mData.getPreviewContentType();
            Assert.isTrue(ContentType.isImageType(previewType) ||
                    ContentType.isVideoType(previewType));

            final Uri previewUri = mData.getShowDraft() ?
                    mData.getDraftPreviewUri() : mData.getPreviewUri();
            if (ContentType.isImageType(previewType)) {
                final Uri imagesUri = mData.getShowDraft() ?
                        MessagingContentProvider.buildDraftImagesUri(mData.getConversationId()) :
                        MessagingContentProvider
                                .buildConversationImagesUri(mData.getConversationId());
                final Rect previewImageBounds = UiUtils.getMeasuredBoundsOnScreen(v);
                mHostInterface.startFullScreenPhotoViewer(
                        previewUri, previewImageBounds, imagesUri);
            } else {
                mHostInterface.startFullScreenVideoViewer(previewUri);
            }
        }
    };

    private final ConversationListItemData mData;

    private int mAnimatingCount;
    private ViewGroup mSwipeableContainer;
    private ViewGroup mCrossSwipeBackground;
    private ViewGroup mSwipeableContent;
    private TextView mConversationNameView;
    private ImageView mWorkProfileIconView;
    private TextView mSnippetTextView;
    private TextView mSubjectTextView;
    private TextView mTimestampTextView;
    private ContactIconView mContactIconView;
    private ImageView mContactCheckmarkView;
    private ImageView mFailedStatusIconView;
    private TextView mSwipeRightView;
    private TextView mSwipeLeftView;
    private AsyncImageView mImagePreviewView;
    private AudioAttachmentView mAudioAttachmentView;
    private TextView mActionView;
    private View mUnreadView;
    private ImageView mPinView;
    private HostInterface mHostInterface;
    private boolean mSwipesRight;
    /** Why the last message did not go out or come in, or 0. */
    private int mFailureText;

    public ConversationListItemView(final Context context, final AttributeSet attrs) {
        super(context, attrs);
        mData = new ConversationListItemData();
        final Resources res = context.getResources();
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        mSwipeableContainer = findViewById(R.id.swipeableContainer);
        mCrossSwipeBackground = findViewById(R.id.crossSwipeBackground);
        mSwipeableContent = findViewById(R.id.swipeableContent);
        mConversationNameView = findViewById(R.id.conversation_name);
        mSnippetTextView = findViewById(R.id.conversation_snippet);
        mSubjectTextView = findViewById(R.id.conversation_subject);
        mWorkProfileIconView = findViewById(R.id.work_profile_icon);
        mTimestampTextView = findViewById(R.id.conversation_timestamp);
        mContactIconView = findViewById(R.id.conversation_icon);
        mContactCheckmarkView = findViewById(R.id.conversation_checkmark);
        mFailedStatusIconView = findViewById(R.id.conversation_failed_status_icon);
        mSwipeRightView = findViewById(R.id.zo_swipe_right);
        mSwipeLeftView = findViewById(R.id.zo_swipe_left);
        mImagePreviewView = findViewById(R.id.conversation_image_preview);
        mAudioAttachmentView = findViewById(R.id.audio_attachment_view);
        mActionView = findViewById(R.id.zo_conv_action);
        mUnreadView = findViewById(R.id.zo_conv_unread);
        mPinView = findViewById(R.id.zo_conv_pin);
        mConversationNameView.addOnLayoutChangeListener(this);
        mSnippetTextView.addOnLayoutChangeListener(this);

        final Resources resources = getContext().getResources();
        final Resources.Theme theme = getContext().getTheme();
        mListItemReadColor = resources.getColor(R.color.conversation_list_item_read, theme);
        mListItemUnreadColor = resources.getColor(R.color.conversation_list_item_unread, theme);

        mListItemReadTypeface = Typefaces.getRobotoNormal();
        mListItemUnreadTypeface = Typefaces.getRobotoBold();

        setTransitionGroup(true);
    }

    @Override
    public void onLayoutChange(final View v, final int left, final int top, final int right,
            final int bottom, final int oldLeft, final int oldTop, final int oldRight,
            final int oldBottom) {
        if (v == mConversationNameView) {
            setConversationName();
        } else if (v == mSnippetTextView) {
            setSnippet();
        } else if (v == mSubjectTextView) {
            setSubject();
        }
    }

    private void setWorkProfileIcon() {
        mWorkProfileIconView.setVisibility(mData.isEnterprise() ? View.VISIBLE : View.GONE);
    }

    private void setConversationName() {
        final Context ctx = getContext();
        final boolean isSelected = isSelected();
        if (mData.getIsRead() || mData.getShowDraft()) {
            mConversationNameView.setTextColor(
                    isSelected
                            ? ZeroOneMessagingStyleEngine.getOnPrimaryContainer(ctx)
                            : ZeroOneMessagingStyleEngine.getTextPrimary(ctx));
            mConversationNameView.setTypeface(mListItemReadTypeface);
        } else {
            mConversationNameView.setTextColor(
                    isSelected
                            ? ZeroOneMessagingStyleEngine.getOnPrimaryContainer(ctx)
                            : ZeroOneMessagingStyleEngine.getTextPrimary(ctx));
            mConversationNameView.setTypeface(mListItemUnreadTypeface);
        }

        final String conversationName = mData.getName();

        // For group conversations, ellipsize the group members that do not fit
        final CharSequence ellipsizedName = UiUtils.commaEllipsize(
                conversationName,
                mConversationNameView.getPaint(),
                mConversationNameView.getMeasuredWidth(),
                getPlusOneString(),
                getPlusNString());
        // RTL : To format conversation name if it happens to be phone number.
        final BidiFormatter bidiFormatter = BidiFormatter.getInstance();
        final String bidiFormattedName = bidiFormatter.unicodeWrap(
                ellipsizedName.toString(),
                TextDirectionHeuristicsCompat.LTR);

        mConversationNameView.setText(bidiFormattedName);
    }

    private static String getPlusOneString() {
        if (sPlusOneString == null) {
            sPlusOneString =  Factory.get().getApplicationContext().getResources()
                    .getString(R.string.plus_one);
        }
        return sPlusOneString;
    }

    private static String getPlusNString() {
        if (sPlusNString == null) {
            sPlusNString =  Factory.get().getApplicationContext().getResources()
                    .getString(R.string.plus_n);
        }
        return sPlusNString;
    }

    private void setSubject() {
        final String subjectText = mData.getShowDraft() ?
                mData.getDraftSubject() :
                    MmsUtils.cleanseMmsSubject(getContext().getResources(), mData.getSubject());
        if (!TextUtils.isEmpty(subjectText)) {
            final String subjectPrepend = getResources().getString(R.string.subject_label);
            mSubjectTextView.setText(TextUtils.concat(subjectPrepend, subjectText));
            mSubjectTextView.setVisibility(VISIBLE);
        } else {
            mSubjectTextView.setVisibility(GONE);
        }
    }

    private void setSnippet() {
        mSnippetTextView.setText(mFailureText != 0
                ? getResources().getString(mFailureText) : getSnippetText());
    }

    // Resource Ids of content descriptions prefixes for different message status.
    private static final int [][][] sPrimaryContentDescriptions = {
        // 1:1 conversation
        {
            // Incoming message
            {
                R.string.one_on_one_incoming_failed_message_prefix,
                R.string.one_on_one_incoming_successful_message_prefix
            },
            // Outgoing message
            {
                R.string.one_on_one_outgoing_failed_message_prefix,
                R.string.one_on_one_outgoing_successful_message_prefix,
                R.string.one_on_one_outgoing_draft_message_prefix,
                R.string.one_on_one_outgoing_sending_message_prefix,
            }
        },

        // Group conversation
        {
            // Incoming message
            {
                R.string.group_incoming_failed_message_prefix,
                R.string.group_incoming_successful_message_prefix,
            },
            // Outgoing message
            {
                R.string.group_outgoing_failed_message_prefix,
                R.string.group_outgoing_successful_message_prefix,
                R.string.group_outgoing_draft_message_prefix,
                R.string.group_outgoing_sending_message_prefix,
            }
        }
    };

    // Resource Id of the secondary part of the content description for an edge case of a message
    // which is in both draft status and failed status.
    private static final int sSecondaryContentDescription =
                                        R.string.failed_message_content_description;

    // 1:1 versus group
    private static final int CONV_TYPE_ONE_ON_ONE_INDEX = 0;
    private static final int CONV_TYPE_ONE_GROUP_INDEX = 1;
    // Direction
    private static final int DIRECTION_INCOMING_INDEX = 0;
    private static final int DIRECTION_OUTGOING_INDEX = 1;
    // Message status
    private static final int MESSAGE_STATUS_FAILED_INDEX = 0;
    private static final int MESSAGE_STATUS_SUCCESSFUL_INDEX = 1;
    private static final int MESSAGE_STATUS_DRAFT_INDEX = 2;
    private static final int MESSAGE_STATUS_SENDING_INDEX = 3;

    private static final int WIDTH_FOR_ACCESSIBLE_CONVERSATION_NAME = 600;

    public static String buildContentDescription(final Resources resources,
            final ConversationListItemData data, final TextPaint conversationNameViewPaint) {
        int messageStatusIndex;
        boolean outgoingSnippet = data.getIsMessageTypeOutgoing() || data.getShowDraft();
        if (outgoingSnippet) {
            if (data.getShowDraft()) {
                messageStatusIndex = MESSAGE_STATUS_DRAFT_INDEX;
            } else if (data.getIsSendRequested()) {
                messageStatusIndex = MESSAGE_STATUS_SENDING_INDEX;
            } else {
                messageStatusIndex = data.getIsFailedStatus() ? MESSAGE_STATUS_FAILED_INDEX
                        : MESSAGE_STATUS_SUCCESSFUL_INDEX;
            }
        } else {
            messageStatusIndex = data.getIsFailedStatus() ? MESSAGE_STATUS_FAILED_INDEX
                    : MESSAGE_STATUS_SUCCESSFUL_INDEX;
        }

        int resId = sPrimaryContentDescriptions
                [data.getIsGroup() ? CONV_TYPE_ONE_GROUP_INDEX : CONV_TYPE_ONE_ON_ONE_INDEX]
                [outgoingSnippet ? DIRECTION_OUTGOING_INDEX : DIRECTION_INCOMING_INDEX]
                [messageStatusIndex];

        final String snippetText = data.getShowDraft() ?
                data.getDraftSnippetText() : data.getSnippetText();

        final String conversationName = data.getName();
        String senderOrConvName = outgoingSnippet ? conversationName : data.getSnippetSenderName();

        String primaryContentDescription = resources.getString(resId, senderOrConvName,
                snippetText == null ? "" : snippetText,
                data.getFormattedTimestamp(),
                // This is used only for incoming group messages
                conversationName);
        String contentDescription = primaryContentDescription;

        // An edge case : for an outgoing message, it might be in both draft status and
        // failed status.
        if (outgoingSnippet && data.getShowDraft() && data.getIsFailedStatus()) {
            StringBuilder contentDescriptionBuilder = new StringBuilder();
            contentDescriptionBuilder.append(primaryContentDescription);

            String secondaryContentDescription =
                    resources.getString(sSecondaryContentDescription);
            contentDescriptionBuilder.append(" ");
            contentDescriptionBuilder.append(secondaryContentDescription);
            contentDescription = contentDescriptionBuilder.toString();
        }
        return contentDescription;
    }

    /**
     * Fills in the data associated with this view.
     *
     * @param cursor The cursor from a ConversationList that this view is in, pointing to its
     * entry.
     */
    public void bind(final Cursor cursor, final HostInterface hostInterface) {
        // Update our UI model
        mHostInterface = hostInterface;
        mData.bind(cursor);

        resetAnimatingState();

        mSwipeableContainer.setOnClickListener(this);
        mSwipeableContainer.setOnLongClickListener(this);

        final Resources resources = getContext().getResources();

        int color;
        final Typeface typeface;
        final int typefaceStyle = mData.getShowDraft() ? Typeface.ITALIC : Typeface.NORMAL;
        final String snippetText = getSnippetText();

        if (mData.getIsRead() || mData.getShowDraft()) {
            color = mListItemReadColor;
            typeface = mListItemReadTypeface;
        } else {
            color = mListItemUnreadColor;
            typeface = mListItemUnreadTypeface;
        }

        mSnippetTextView.setMaxLines(
                TextUtils.isEmpty(snippetText) && !mData.getIsFailedStatus() ? 0 : SNIPPET_LINE_COUNT);
        mSnippetTextView.setTextColor(color);
        mSnippetTextView.setTypeface(typeface, typefaceStyle);
        mSubjectTextView.setTextColor(color);
        mSubjectTextView.setTypeface(typeface, typefaceStyle);

        final boolean isDefaultSmsApp = PhoneUtils.getDefault().isDefaultSmsApp();
        // don't show the error state unless we're the default sms app
        final boolean isFailed = mData.getIsFailedStatus() && isDefaultSmsApp;
        // It takes the place of the message: too long for the end of the row, and more useful
        mFailureText = !isFailed ? 0 : mData.getIsMessageTypeOutgoing()
                ? MmsUtils.mapRawStatusToErrorResourceId(
                        mData.getMessageStatus(), mData.getMessageRawTelephonyStatus())
                : R.string.message_status_download_failed;

        setSnippet();
        setConversationName();
        setSubject();
        setWorkProfileIcon();
        setContentDescription(buildContentDescription(resources, mData,
                mConversationNameView.getPaint()));

        mTimestampTextView.setTypeface(mListItemReadTypeface, typefaceStyle);
        if (mData.getShowDraft()
                || mData.getMessageStatus() == MessageData.BUGLE_STATUS_OUTGOING_DRAFT
                // also check for unknown status which we get because sometimes the conversation
                // row is left with a latest_message_id of a no longer existing message and
                // therefore the join values come back as null (or in this case zero).
                || mData.getMessageStatus() == MessageData.BUGLE_STATUS_UNKNOWN) {
            mTimestampTextView.setText(R.string.conversation_list_item_view_draft_message);
        } else if (mData.getIsSendRequested()) {
            mTimestampTextView.setText(R.string.message_status_sending);
        } else {
            mTimestampTextView.setText(mData.getFormattedTimestamp());
        }

        final boolean isSelected = mHostInterface.isConversationSelected(mData.getConversationId());
        setSelected(isSelected);

        final Context ctx = getContext();
        final boolean isUnread = !mData.getIsRead() && !mData.getShowDraft();
        mSwipeableContent.setBackground(
                ZeroOneMessagingStyleEngine.createConversationCardBackground(
                        ctx, isUnread, isSelected, 24f, 24f));
        mSwipeableContent.setElevation(
                ZeroOneMessagingStyleEngine.dp(
                        ctx, ZeroOneMessagingStyleEngine.isSoftDepth(ctx)
                                ? (isUnread ? 4f : 2.5f) : 0f));
        mConversationNameView.setTextColor(
                isSelected
                        ? ZeroOneMessagingStyleEngine.getOnPrimaryContainer(ctx)
                        : ZeroOneMessagingStyleEngine.getTextPrimary(ctx));
        mSnippetTextView.setTextColor(
                isSelected
                        ? ZeroOneMessagingStyleEngine.getOnPrimaryContainer(ctx)
                        : isFailed ? ZeroOneMessagingStyleEngine.getDangerText(ctx) : (isUnread
                                ? ZeroOneMessagingStyleEngine.getTextPrimary(ctx)
                                : ZeroOneMessagingStyleEngine.getTextSecondary(ctx)));
        mTimestampTextView.setTextColor(
                isSelected
                        ? ZeroOneMessagingStyleEngine.getOnPrimaryContainer(ctx)
                        : ZeroOneMessagingStyleEngine.getTextSecondary(ctx));

        mPinView.setVisibility(ZeroOneMessagingPrefs.isConversationPinned(
                ctx, mData.getConversationId()) ? VISIBLE : GONE);
        mPinView.setImageTintList(ColorStateList.valueOf(isSelected
                ? ZeroOneMessagingStyleEngine.getOnPrimaryContainer(ctx)
                : ZeroOneMessagingStyleEngine.getTextSecondary(ctx)));
        mUnreadView.setVisibility(isUnread ? VISIBLE : GONE);
        mUnreadView.setBackground(ZeroOneUi.shape(ZeroOneMessagingStyleEngine.getPrimary(ctx),
                ZeroOneMessagingStyleEngine.dp(ctx, 5f)));
        bindAction(ctx, snippetText, isUnread);
        Uri iconUri = null;
        int contactIconVisibility = GONE;
        int checkmarkVisiblity = GONE;
        int failStatusVisiblity = GONE;
        if (isSelected) {
            checkmarkVisiblity = VISIBLE;
        } else {
            contactIconVisibility = VISIBLE;
            // Only show the fail icon if it is not a group conversation.
            // And also require that we be the default sms app.
            if (mData.getIsFailedStatus() && !mData.getIsGroup() && isDefaultSmsApp) {
                failStatusVisiblity = VISIBLE;
            }
        }
        if (mData.getIcon() != null) {
            iconUri = Uri.parse(mData.getIcon());
        }
        mContactIconView.setImageResourceUri(iconUri, mData.getParticipantContactId(),
                mData.getParticipantLookupKey(), mData.getOtherParticipantNormalizedDestination());
        mContactIconView.setVisibility(contactIconVisibility);
        mContactIconView.setOnLongClickListener(this);
        mContactIconView.setClickable(!mHostInterface.isSelectionMode());
        mContactIconView.setLongClickable(!mHostInterface.isSelectionMode());

        mContactCheckmarkView.setVisibility(checkmarkVisiblity);
        mFailedStatusIconView.setVisibility(failStatusVisiblity);

        final Uri previewUri = mData.getShowDraft() ?
                mData.getDraftPreviewUri() : mData.getPreviewUri();
        final String previewContentType = mData.getShowDraft() ?
                mData.getDraftPreviewContentType() : mData.getPreviewContentType();
        OnClickListener previewClickListener = null;
        Uri previewImageUri = null;
        int previewImageVisibility = GONE;
        int audioPreviewVisiblity = GONE;
        if (previewUri != null && !TextUtils.isEmpty(previewContentType)) {
            if (ContentType.isAudioType(previewContentType)) {
                boolean incoming = !(mData.getShowDraft() || mData.getIsMessageTypeOutgoing());
                mAudioAttachmentView.bind(previewUri, incoming, false);
                audioPreviewVisiblity = VISIBLE;
            } else if (ContentType.isVideoType(previewContentType)) {
                previewImageUri = UriUtil.getUriForResourceId(
                        getContext(), R.drawable.ic_preview_play);
                previewClickListener = fullScreenPreviewClickListener;
                previewImageVisibility = VISIBLE;
            } else if (ContentType.isImageType(previewContentType)) {
                previewImageUri = previewUri;
                previewClickListener = fullScreenPreviewClickListener;
                previewImageVisibility = VISIBLE;
            }
        }

        final int imageSize = resources.getDimensionPixelSize(
                R.dimen.conversation_list_image_preview_size);
        mImagePreviewView.setImageResourceId(
                new UriImageRequestDescriptor(previewImageUri, imageSize, imageSize,
                        true /* allowCompression */, false /* isStatic */, false /*cropToCircle*/,
                        ImageUtils.DEFAULT_CIRCLE_BACKGROUND_COLOR /* circleBackgroundColor */,
                        ImageUtils.DEFAULT_CIRCLE_STROKE_COLOR /* circleStrokeColor */));
        mImagePreviewView.setOnLongClickListener(this);
        mImagePreviewView.setVisibility(previewImageVisibility);
        mImagePreviewView.setOnClickListener(previewClickListener);
        mAudioAttachmentView.setOnLongClickListener(this);
        mAudioAttachmentView.setVisibility(audioPreviewVisiblity);

        final boolean deletes = !mData.getIsArchived() && PrefsUtils.isSwipeRightToDeleteEnabled();
        bindSwipe(ctx, mSwipeRightView, true,
                deletes ? R.drawable.ic_zo_delete
                        : mData.getIsArchived() ? R.drawable.ic_zo_unarchive
                                : R.drawable.ic_zo_archive,
                deletes ? R.string.action_delete
                        : mData.getIsArchived() ? R.string.zo_msg_put_back
                                : R.string.action_archive);
        bindSwipe(ctx, mSwipeLeftView, false,
                mData.getIsRead() ? R.drawable.ic_zo_mark_unread : R.drawable.ic_zo_mark_read,
                mData.getIsRead() ? R.string.zo_msg_filter_unread : R.string.zo_msg_read);
    }

    /** The button at the end of the row: copies a code, or puts an archived chat back. */
    private void bindAction(final Context ctx, final String snippetText, final boolean isUnread) {
        final ZeroOneOtpDetector.SmartAction code =
                !mData.getIsArchived() && !mData.getShowDraft() && !mData.getIsMessageTypeOutgoing()
                        && ZeroOneMessagingPrefs.isOtpDetectionEnabled(ctx)
                                ? ZeroOneOtpDetector.extractSmartAction(snippetText) : null;
        if (mHostInterface.isSelectionMode() || (code == null && !mData.getIsArchived())) {
            mActionView.setVisibility(GONE);
            mActionView.setOnClickListener(null);
            mTimestampTextView.setVisibility(VISIBLE);
            return;
        }
        mActionView.setVisibility(VISIBLE);
        mTimestampTextView.setVisibility(GONE);
        final int color = ZeroOneMessagingStyleEngine.getOnPrimaryContainer(ctx);
        mActionView.setTextColor(color);
        mActionView.setBackground(
                ZeroOneMessagingStyleEngine.createHeaderPillBackground(ctx, true));
        final String conversationId = mData.getConversationId();
        if (code == null) {
            mActionView.setText(R.string.zo_msg_put_back);
            mActionView.setContentDescription(null);
            mActionView.setCompoundDrawablesRelative(null, null, null, null);
            mActionView.setOnClickListener(v -> archive(conversationId, false));
            return;
        }
        mActionView.setText(code.code);
        mActionView.setContentDescription(ctx.getString(R.string.zo_msg_copy_otp_action, code.code));
        mActionView.setCompoundDrawablesRelative(
                icon(ctx, R.drawable.ic_zo_copy, color, 18f), null, null, null);
        mActionView.setOnClickListener(v -> {
            ZeroOneMessagingStyleEngine.animateBounce(v);
            ZeroOneOtpDetector.copySmartCodeToClipboard(ctx, code);
            if (code.type == ZeroOneOtpDetector.SmartAction.TYPE_OTP && isUnread) {
                MarkAsReadAction.markAsRead(conversationId);
            }
        });
    }

    private static Drawable icon(final Context ctx, final int res, final int color,
            final float sizeDp) {
        final Drawable icon = ctx.getDrawable(res).mutate();
        final int size = ZeroOneMessagingStyleEngine.dpInt(ctx, sizeDp);
        icon.setBounds(0, 0, size, size);
        icon.setTint(color);
        return icon;
    }

    private static void bindSwipe(final Context ctx, final TextView view, final boolean right,
            final int iconRes, final int textRes) {
        final int color = right && textRes == R.string.action_delete
                ? ZeroOneMessagingStyleEngine.getDangerText(ctx)
                : ZeroOneMessagingStyleEngine.getOnPrimaryContainer(ctx);
        final Drawable icon = icon(ctx, iconRes, color, 24f);
        view.setText(textRes);
        view.setTextColor(color);
        // By side of the screen, as the swipe goes, whatever way the language is written
        view.setCompoundDrawables(right ? icon : null, null, right ? null : icon, null);
    }

    public boolean isSwipeAnimatable() {
        return mHostInterface.isSwipeAnimatable();
    }

    public float getSwipeTranslationX() {
        return mSwipeableContainer.getTranslationX();
    }

    public void setSwipeTranslationX(final float translationX) {
        mSwipeableContainer.setTranslationX(translationX);
        final boolean right = translationX > 0;
        mCrossSwipeBackground.setVisibility(translationX == 0 ? View.GONE : View.VISIBLE);
        mSwipeRightView.setVisibility(translationX > 0 ? VISIBLE : GONE);
        mSwipeLeftView.setVisibility(translationX < 0 ? VISIBLE : GONE);
        if (translationX != 0 && (mCrossSwipeBackground.getBackground() == null
                || mSwipesRight != right)) {
            mSwipesRight = right;
            final Context ctx = getContext();
            final boolean deletes = right && !mData.getIsArchived()
                    && PrefsUtils.isSwipeRightToDeleteEnabled();
            mCrossSwipeBackground.setBackground(ZeroOneUi.shape(
                    deletes ? ZeroOneMessagingStyleEngine.getDangerContainer(ctx)
                            : ZeroOneMessagingStyleEngine.getPrimaryContainer(ctx),
                    ZeroOneMessagingStyleEngine.dp(ctx, 24f)));
        }
    }

    public void onSwipeComplete(int swipeDirection) {
        final String conversationId = mData.getConversationId();
        if (swipeDirection == ConversationListSwipeHelper.SWIPE_DIRECTION_LEFT) {
            if (mData.getIsRead()) {
                MarkAsUnreadAction.markAsUnread(conversationId);
            } else {
                MarkAsReadAction.markAsRead(conversationId);
            }
            // The chat stays where it is, so the row comes back
            postDelayed(() -> {
                if (conversationId.equals(mData.getConversationId())) {
                    ObjectAnimator.ofFloat(this, "swipeTranslationX", 0f).setDuration(180).start();
                } else {
                    setSwipeTranslationX(0f);
                }
            }, getResources().getInteger(R.integer.swipe_duration_ms) + 20L);
            return;
        }
        if (!mData.getIsArchived() && PrefsUtils.isSwipeRightToDeleteEnabled()) {
            mData.deleteConversation();
            UiUtils.showSnackBar(getContext(), getRootView(),
                    getResources().getString(R.string.conversation_deleted));
            return;
        }
        archive(conversationId, !mData.getIsArchived());
    }

    private void archive(final String conversationId, final boolean archive) {
        setArchived(conversationId, archive);
        final View anchor = mHostInterface.getSnackBarAnchor();
        UiUtils.showSnackBarWithCustomAction(getContext(), getRootView(),
                getResources().getString(archive
                        ? R.string.archived_toast_message : R.string.unarchived_toast_message, 1),
                SnackBar.Action.createUndoAction(() -> setArchived(conversationId, !archive)),
                mHostInterface.getSnackBarInteractions(),
                anchor == null ? null : SnackBar.Placement.above(anchor));
    }

    private static void setArchived(final String conversationId, final boolean archive) {
        if (archive) {
            UpdateConversationArchiveStatusAction.archiveConversation(conversationId);
        } else {
            UpdateConversationArchiveStatusAction.unarchiveConversation(conversationId);
        }
    }

    private void setShortAndLongClickable(final boolean clickable) {
        setClickable(clickable);
        setLongClickable(clickable);
    }

    private void resetAnimatingState() {
        mAnimatingCount = 0;
        setShortAndLongClickable(true);
        setSwipeTranslationX(0);
    }

    /**
     * Notifies this view that it is undergoing animation. This view should disable its click
     * targets.
     *
     * The animating counter is used to reset the swipe controller when the counter becomes 0. A
     * positive counter also makes the view not clickable.
     */
    public final void setAnimating(final boolean animating) {
        final int oldAnimatingCount = mAnimatingCount;
        if (animating) {
            mAnimatingCount++;
        } else {
            mAnimatingCount--;
            if (mAnimatingCount < 0) {
                mAnimatingCount = 0;
            }
        }

        if (mAnimatingCount == 0) {
            // New count is 0. All animations ended.
            setShortAndLongClickable(true);
        } else if (oldAnimatingCount == 0) {
            // New count is > 0. Waiting for some animations to end.
            setShortAndLongClickable(false);
        }
    }

    public boolean isAnimating() {
        return mAnimatingCount > 0;
    }

    /**
     * {@inheritDoc} from OnClickListener
     */
    @Override
    public void onClick(final View v) {
        processClick(v, false);
    }

    /**
     * {@inheritDoc} from OnLongClickListener
     */
    @Override
    public boolean onLongClick(final View v) {
        return processClick(v, true);
    }

    private boolean processClick(final View v, final boolean isLongClick) {
        Assert.isTrue(v == mSwipeableContainer || v == mContactIconView || v == mImagePreviewView);
        Assert.notNull(mData.getName());

        if (mHostInterface != null) {
            mHostInterface.onConversationClicked(mData, isLongClick, this);
            return true;
        }
        return false;
    }

    public View getSwipeableContent() {
        return mSwipeableContent;
    }

    public View getContactIconView() {
        return mContactIconView;
    }

    private String getSnippetText() {
        String snippetText = mData.getShowDraft() ?
                mData.getDraftSnippetText() : mData.getSnippetText();
        final String previewContentType = mData.getShowDraft() ?
                mData.getDraftPreviewContentType() : mData.getPreviewContentType();
        if (TextUtils.isEmpty(snippetText)) {
            Resources resources = getResources();
            // Use the attachment type as a snippet so the preview doesn't look odd
            if (ContentType.isAudioType(previewContentType)) {
                snippetText = resources.getString(R.string.conversation_list_snippet_audio_clip);
            } else if (ContentType.isImageType(previewContentType)) {
                snippetText = resources.getString(R.string.conversation_list_snippet_picture);
            } else if (ContentType.isVideoType(previewContentType)) {
                snippetText = resources.getString(R.string.conversation_list_snippet_video);
            } else if (ContentType.isVCardType(previewContentType)) {
                snippetText = resources.getString(R.string.conversation_list_snippet_vcard);
            }
        }
        if (!TextUtils.isEmpty(snippetText) && !mData.getShowDraft()) {
            if (mData.getIsMessageTypeOutgoing()) {
                return getResources().getString(R.string.zo_msg_you_wrote, snippetText);
            }
            if (mData.getIsGroup() && !TextUtils.isEmpty(mData.getSnippetSenderName())) {
                return mData.getSnippetSenderName() + ": " + snippetText;
            }
        }
        return snippetText;
    }
}

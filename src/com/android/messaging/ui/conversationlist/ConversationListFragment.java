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

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Bundle;
import android.os.Parcelable;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewGroup.MarginLayoutParams;
import android.view.ViewPropertyAnimator;
import android.view.accessibility.AccessibilityManager;
import android.widget.AbsListView;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.ViewGroupCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.loader.app.LoaderManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.android.messaging.R;
import com.android.messaging.datamodel.DataModel;
import com.android.messaging.datamodel.action.MarkAsReadAction;
import com.android.messaging.datamodel.binding.Binding;
import com.android.messaging.datamodel.binding.BindingBase;
import com.android.messaging.datamodel.data.ConversationListData;
import com.android.messaging.datamodel.data.ConversationListData.ConversationListDataListener;
import com.android.messaging.datamodel.data.ConversationListItemData;
import com.android.messaging.ui.ListEmptyView;
import com.android.messaging.ui.SnackBarInteraction;
import com.android.messaging.ui.UIIntents;
import com.android.messaging.util.AccessibilityUtil;
import com.android.messaging.util.ImeUtil;
import com.android.messaging.util.LogUtil;
import com.android.messaging.util.UiUtils;
import com.android.messaging.zeroone.ZeroOneFilteredCursorWrapper;
import com.android.messaging.zeroone.ZeroOneMessagingPrefs;
import com.android.messaging.zeroone.ZeroOneMessagingStyleEngine;
import com.android.messaging.zeroone.ZeroOneOtpPruner;
import com.android.messaging.zeroone.ZeroOneStarredMessagesActivity;
import com.android.messaging.zeroone.ZeroOneVaultHelper;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;

import java.util.ArrayList;
import java.util.List;

/**
 * Shows a list of conversations.
 */
public class ConversationListFragment extends Fragment implements ConversationListDataListener,
        ConversationListItemView.HostInterface {
    private static final String BUNDLE_ARCHIVED_MODE = "archived_mode";
    private static final String BUNDLE_FORWARD_MESSAGE_MODE = "forward_message_mode";

    private MenuItem mShowBlockedMenuItem;
    private boolean mArchiveMode;
    private boolean mBlockedAvailable;
    private boolean mForwardMessageMode;

    public interface ConversationListFragmentHost {
        void onConversationClick(final ConversationListData listData,
                                        final ConversationListItemData conversationListItemData,
                                        final boolean isLongClick,
                                        final ConversationListItemView conversationView);
        void onCreateConversationClick();
        boolean isConversationSelected(final String conversationId);
        boolean isSwipeAnimatable();
        boolean isSelectionMode();
        boolean hasWindowFocus();
    }

    private ConversationListFragmentHost mHost;
    private RecyclerView mRecyclerView;
    private ExtendedFloatingActionButton mStartNewConversationButton;
    private ListEmptyView mEmptyListMessageView;
    private ConversationListAdapter mAdapter;
    @Nullable private Cursor mRawCursor;
    private int mZeroOneFilterMode = ZeroOneFilteredCursorWrapper.FILTER_ALL;
    private String mZeroOneSearchQuery = "";
    @Nullable private TextView mChipAll;
    @Nullable private TextView mChipUnread;
    @Nullable private TextView mChipOtp;
    @Nullable private TextView mChipPersonal;
    @Nullable private TextView mChipSpam;
    @Nullable private TextView mChipVault;
    @Nullable private TextView mChipStarred;
    @Nullable private TextView mChipMarkRead;

    // Saved Instance State Data - only for temporal data which is nice to maintain but not
    // critical for correctness.
    private static final String SAVED_INSTANCE_STATE_LIST_VIEW_STATE_KEY =
            "conversationListViewState";
    private Parcelable mListState;

    final Binding<ConversationListData> mListBinding = BindingBase.createBinding(this);

    public static ConversationListFragment createArchivedConversationListFragment() {
        return createConversationListFragment(BUNDLE_ARCHIVED_MODE);
    }

    public static ConversationListFragment createForwardMessageConversationListFragment() {
        return createConversationListFragment(BUNDLE_FORWARD_MESSAGE_MODE);
    }

    public static ConversationListFragment createConversationListFragment(String modeKeyName) {
        final ConversationListFragment fragment = new ConversationListFragment();
        if (modeKeyName != null) {
            final Bundle bundle = new Bundle();
            bundle.putBoolean(modeKeyName, true);
            fragment.setArguments(bundle);
        }
        return fragment;
    }

    /**
     * {@inheritDoc} from Fragment
     */
    @Override
    public void onCreate(final Bundle bundle) {
        super.onCreate(bundle);
        mListBinding.getData().init(LoaderManager.getInstance(this), mListBinding);
        mAdapter = new ConversationListAdapter(getActivity(), null, this);
    }

    @Override
    public void onResume() {
        super.onResume();

        mHost = (ConversationListFragmentHost) getActivity();
        setScrolledToNewestConversationIfNeeded();
        if (getContext() != null && !mArchiveMode && !mForwardMessageMode) {
            ZeroOneOtpPruner.maybePruneAsync(getContext());
        }

        updateUi();
    }

    public void setScrolledToNewestConversationIfNeeded() {
        if (!mArchiveMode
                && !mForwardMessageMode
                && isScrolledToFirstConversation()
                && mHost.hasWindowFocus()) {
            mListBinding.getData().setScrolledToNewestConversation(true);
        }
    }

    private boolean isScrolledToFirstConversation() {
        int firstItemPosition = ((LinearLayoutManager) mRecyclerView.getLayoutManager())
                .findFirstCompletelyVisibleItemPosition();
        return firstItemPosition == 0;
    }

    /**
     * {@inheritDoc} from Fragment
     */
    @Override
    public void onDestroy() {
        super.onDestroy();
        mListBinding.unbind();
        mHost = null;
    }

    /**
     * {@inheritDoc} from Fragment
     */
    @Override
    public View onCreateView(final LayoutInflater inflater, final ViewGroup container,
            final Bundle savedInstanceState) {
        final ViewGroup rootView = (ViewGroup) inflater.inflate(R.layout.conversation_list_fragment,
                container, false);
        mRecyclerView = rootView.findViewById(android.R.id.list);
        mEmptyListMessageView = rootView.findViewById(R.id.no_conversations_view);
        mEmptyListMessageView.setImageHint(R.drawable.ic_oobe_conv_list);
        // The default behavior for default layout param generation by LinearLayoutManager is to
        // provide width and height of WRAP_CONTENT, but this is not desirable for
        // ConversationListFragment; the view in each row should be a width of MATCH_PARENT so that
        // the entire row is tappable.
        final Activity activity = getActivity();
        final LinearLayoutManager manager = new LinearLayoutManager(activity) {
            @Override
            public RecyclerView.LayoutParams generateDefaultLayoutParams() {
                return new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
            }
        };
        mRecyclerView.setLayoutManager(manager);
        mRecyclerView.setHasFixedSize(true);
        mRecyclerView.setAdapter(mAdapter);
        mRecyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            int mCurrentState = AbsListView.OnScrollListener.SCROLL_STATE_IDLE;

            @Override
            public void onScrolled(@NonNull final RecyclerView recyclerView, final int dx,
                                   final int dy) {
                if (mCurrentState == AbsListView.OnScrollListener.SCROLL_STATE_TOUCH_SCROLL
                        || mCurrentState == AbsListView.OnScrollListener.SCROLL_STATE_FLING) {
                    ImeUtil.get().hideImeKeyboard(getActivity(), mRecyclerView);
                }

                if (isScrolledToFirstConversation()) {
                    setScrolledToNewestConversationIfNeeded();
                } else {
                    mListBinding.getData().setScrolledToNewestConversation(false);
                }
            }

            @Override
            public void onScrollStateChanged(@NonNull final RecyclerView recyclerView,
                                             final int newState) {
                mCurrentState = newState;
            }
        });
        mRecyclerView.addOnItemTouchListener(new ConversationListSwipeHelper(mRecyclerView));

        if (savedInstanceState != null) {
            mListState = savedInstanceState.getParcelable(SAVED_INSTANCE_STATE_LIST_VIEW_STATE_KEY,
                    Parcelable.class);
        }

        mStartNewConversationButton = rootView.findViewById(R.id.start_new_conversation_button);
        if (mArchiveMode || mForwardMessageMode) {
            mStartNewConversationButton.setVisibility(View.GONE);
        } else {
            mStartNewConversationButton.setVisibility(View.VISIBLE);
            ZeroOneMessagingStyleEngine.styleExtendedFab(mStartNewConversationButton);
            mStartNewConversationButton.setOnClickListener(clickView -> {
                ZeroOneMessagingStyleEngine.animateBounce(clickView);
                mHost.onCreateConversationClick();
            });
        }

        setupZeroOneInboxUi(rootView);

        // The root view has a non-null background, which by default is deemed by the framework
        // to be a "transition group," where all child views are animated together during an
        // activity transition. However, we want each individual items in the recycler view to
        // show explode animation themselves, so we explicitly tag the root view to be a non-group.
        ViewGroupCompat.setTransitionGroup(rootView, false);

        setHasOptionsMenu(true);
        return rootView;
    }

    private void setupZeroOneInboxUi(@NonNull ViewGroup rootView) {
        final Context ctx = requireContext();
        rootView.setBackground(ZeroOneMessagingStyleEngine.createCanvasBackground(ctx));

        final View headerContainer = rootView.findViewById(R.id.zo_msg_header_container);
        final boolean showHeader = !mArchiveMode && !mForwardMessageMode;
        if (headerContainer != null) {
            headerContainer.setVisibility(showHeader ? View.VISIBLE : View.GONE);
        }

        if (showHeader) {
            ViewCompat.setOnApplyWindowInsetsListener(rootView, (v, insets) -> {
                Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                v.setPadding(v.getPaddingLeft(), bars.top, v.getPaddingRight(), bars.bottom);
                return WindowInsetsCompat.CONSUMED;
            });

            TextView title = rootView.findViewById(R.id.zo_msg_header_title);
            if (title != null) {
                title.setTextColor(ZeroOneMessagingStyleEngine.getTextPrimary(ctx));
            }

            boolean soft = ZeroOneMessagingStyleEngine.isSoftDepth(ctx);
            ImageButton archiveBtn = rootView.findViewById(R.id.zo_msg_archive_btn);
            if (archiveBtn != null) {
                archiveBtn.setImageTintList(
                        ColorStateList.valueOf(ZeroOneMessagingStyleEngine.getTextPrimary(ctx)));
                archiveBtn.setBackground(
                        ZeroOneMessagingStyleEngine.createHeaderPillBackground(ctx, false));
                archiveBtn.setElevation(ZeroOneMessagingStyleEngine.dp(ctx, soft ? 3f : 0f));
                archiveBtn.setOnClickListener(v -> {
                    ZeroOneMessagingStyleEngine.animateBounce(v);
                    UIIntents.get().launchArchivedConversationsActivity(ctx);
                });
            }

            ImageButton settingsBtn = rootView.findViewById(R.id.zo_msg_settings_btn);
            if (settingsBtn != null) {
                settingsBtn.setImageTintList(
                        ColorStateList.valueOf(ZeroOneMessagingStyleEngine.getTextPrimary(ctx)));
                settingsBtn.setBackground(
                        ZeroOneMessagingStyleEngine.createHeaderPillBackground(ctx, false));
                settingsBtn.setElevation(ZeroOneMessagingStyleEngine.dp(ctx, soft ? 3f : 0f));
                settingsBtn.setOnClickListener(v -> {
                    ZeroOneMessagingStyleEngine.animateBounce(v);
                    UIIntents.get().launchSettingsActivity(ctx);
                });
            }

            View searchPill = rootView.findViewById(R.id.zo_msg_search_pill);
            if (searchPill != null) {
                searchPill.setBackground(
                        ZeroOneMessagingStyleEngine.createSearchPillBackground(ctx));
                searchPill.setElevation(ZeroOneMessagingStyleEngine.dp(ctx, soft ? 3.5f : 0f));
            }
            ImageView searchIcon = rootView.findViewById(R.id.zo_msg_search_icon);
            if (searchIcon != null) {
                searchIcon.setImageTintList(
                        ColorStateList.valueOf(ZeroOneMessagingStyleEngine.getTextSecondary(ctx)));
            }

            EditText searchInput = rootView.findViewById(R.id.zo_msg_search_input);
            ImageButton searchClear = rootView.findViewById(R.id.zo_msg_search_clear);
            if (searchInput != null) {
                searchInput.setTextColor(ZeroOneMessagingStyleEngine.getTextPrimary(ctx));
                searchInput.setHintTextColor(ZeroOneMessagingStyleEngine.getTextSecondary(ctx));
                searchInput.addTextChangedListener(new TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                    @Override
                    public void onTextChanged(CharSequence s, int start, int before, int count) {}

                    @Override
                    public void afterTextChanged(Editable s) {
                        mZeroOneSearchQuery = s != null ? s.toString() : "";
                        if (searchClear != null) {
                            searchClear.setVisibility(
                                    TextUtils.isEmpty(mZeroOneSearchQuery) ? View.GONE : View.VISIBLE);
                        }
                        applyZeroOneFilter();
                    }
                });
            }
            if (searchClear != null && searchInput != null) {
                searchClear.setImageTintList(
                        ColorStateList.valueOf(ZeroOneMessagingStyleEngine.getTextSecondary(ctx)));
                searchClear.setOnClickListener(v -> searchInput.setText(""));
            }

            mChipAll = rootView.findViewById(R.id.zo_msg_chip_all);
            mChipUnread = rootView.findViewById(R.id.zo_msg_chip_unread);
            mChipOtp = rootView.findViewById(R.id.zo_msg_chip_otp);
            mChipPersonal = rootView.findViewById(R.id.zo_msg_chip_personal);
            mChipSpam = rootView.findViewById(R.id.zo_msg_chip_spam);
            mChipVault = rootView.findViewById(R.id.zo_msg_chip_vault);
            mChipStarred = rootView.findViewById(R.id.zo_msg_chip_starred);
            mChipMarkRead = rootView.findViewById(R.id.zo_msg_chip_mark_read);

            bindCategoryChip(mChipAll, ZeroOneFilteredCursorWrapper.FILTER_ALL);
            bindCategoryChip(mChipUnread, ZeroOneFilteredCursorWrapper.FILTER_UNREAD);
            bindCategoryChip(mChipOtp, ZeroOneFilteredCursorWrapper.FILTER_OTP);
            bindCategoryChip(mChipPersonal, ZeroOneFilteredCursorWrapper.FILTER_PERSONAL);
            bindCategoryChip(mChipSpam, ZeroOneFilteredCursorWrapper.FILTER_SPAM);

            if (mChipVault != null) {
                mChipVault.setOnClickListener(v -> {
                    ZeroOneMessagingStyleEngine.animateBounce(v);
                    if (mZeroOneFilterMode == ZeroOneFilteredCursorWrapper.FILTER_VAULT) {
                        mZeroOneFilterMode = ZeroOneFilteredCursorWrapper.FILTER_ALL;
                        updateCategoryChipStyles();
                        applyZeroOneFilter();
                    } else {
                        ZeroOneVaultHelper.authenticate(ctx, () -> {
                            mZeroOneFilterMode = ZeroOneFilteredCursorWrapper.FILTER_VAULT;
                            updateCategoryChipStyles();
                            applyZeroOneFilter();
                        });
                    }
                });
            }
            if (mChipStarred != null) {
                mChipStarred.setOnClickListener(v -> {
                    ZeroOneMessagingStyleEngine.animateBounce(v);
                    startActivity(new Intent(ctx, ZeroOneStarredMessagesActivity.class));
                });
            }
            if (mChipMarkRead != null) {
                mChipMarkRead.setOnClickListener(v -> {
                    ZeroOneMessagingStyleEngine.animateBounce(v);
                    markAllConversationsRead(ctx);
                });
            }
            updateCategoryChipStyles();
        }
    }

    private void markAllConversationsRead(@NonNull Context ctx) {
        if (mRawCursor == null || mRawCursor.isClosed()) {
            Toast.makeText(ctx, R.string.zo_msg_none_unread, Toast.LENGTH_SHORT).show();
            return;
        }
        int marked = 0;
        int savedPos = mRawCursor.getPosition();
        ConversationListItemData item = new ConversationListItemData();
        int count = mRawCursor.getCount();
        for (int i = 0; i < count; i++) {
            if (!mRawCursor.moveToPosition(i)) {
                continue;
            }
            item.bind(mRawCursor);
            if (!item.getIsRead() && !TextUtils.isEmpty(item.getConversationId())) {
                MarkAsReadAction.markAsRead(item.getConversationId());
                marked++;
            }
        }
        if (savedPos >= -1 && savedPos <= count) {
            mRawCursor.moveToPosition(savedPos);
        }
        if (marked > 0) {
            Toast.makeText(
                    ctx, getString(R.string.zo_msg_marked_all_read, marked), Toast.LENGTH_SHORT)
                    .show();
        } else {
            Toast.makeText(ctx, R.string.zo_msg_none_unread, Toast.LENGTH_SHORT).show();
        }
    }

    private void bindCategoryChip(@Nullable TextView chip, int filterMode) {
        if (chip == null) {
            return;
        }
        chip.setOnClickListener(v -> {
            ZeroOneMessagingStyleEngine.animateBounce(v);
            if (mZeroOneFilterMode != filterMode) {
                mZeroOneFilterMode = filterMode;
                updateCategoryChipStyles();
                applyZeroOneFilter();
            }
        });
    }

    /**
     * Whether a sideways swipe starting at this screen point should move between the category
     * chips. Only on the inbox (not archive or forward), outside selection, and never on a
     * conversation row, where a sideways swipe archives the conversation.
     */
    public boolean canSwipeCategoriesAt(float rawX, float rawY) {
        if (!isAdded() || mArchiveMode || mForwardMessageMode || mChipAll == null
                || mChipAll.getVisibility() != View.VISIBLE || !mChipAll.isShown()) {
            return false;
        }
        if (mHost != null && mHost.isSelectionMode()) {
            return false;
        }
        if (mZeroOneFilterMode == ZeroOneFilteredCursorWrapper.FILTER_VAULT) {
            return false;
        }
        if (mRecyclerView != null && mRecyclerView.isShown()) {
            int[] pos = new int[2];
            mRecyclerView.getLocationOnScreen(pos);
            View row = mRecyclerView.findChildViewUnder(rawX - pos[0], rawY - pos[1]);
            if (row != null) {
                return false;
            }
        }
        return true;
    }

    /**
     * Selects the category chip next to the current one (All, Unread, OTP, Personal, Spam), as
     * if it was tapped. Vault needs authentication and the action chips open other screens, so
     * they are skipped.
     *
     * @param direction +1 for the next chip, -1 for the previous one
     * @return whether the category changed
     */
    public boolean selectAdjacentCategory(int direction) {
        if (direction != 1 && direction != -1) {
            return false;
        }
        TextView[] chips = {mChipAll, mChipUnread, mChipOtp, mChipPersonal, mChipSpam};
        int[] modes = {
                ZeroOneFilteredCursorWrapper.FILTER_ALL,
                ZeroOneFilteredCursorWrapper.FILTER_UNREAD,
                ZeroOneFilteredCursorWrapper.FILTER_OTP,
                ZeroOneFilteredCursorWrapper.FILTER_PERSONAL,
                ZeroOneFilteredCursorWrapper.FILTER_SPAM,
        };
        java.util.List<Integer> shown = new java.util.ArrayList<>();
        int current = -1;
        for (int i = 0; i < chips.length; i++) {
            if (chips[i] == null || chips[i].getVisibility() != View.VISIBLE) {
                continue;
            }
            if (modes[i] == mZeroOneFilterMode) {
                current = shown.size();
            }
            shown.add(i);
        }
        if (current < 0) {
            return false;
        }
        int target = current + direction;
        if (target < 0 || target >= shown.size()) {
            return false;
        }
        final TextView chip = chips[shown.get(target)];
        if (!chip.performClick()) {
            return false;
        }
        if (mRecyclerView != null) {
            mRecyclerView.scrollToPosition(0);
        }
        // Keep the new chip in view when the row is wider than the screen.
        View row = (View) chip.getParent();
        if (row != null && row.getParent() instanceof android.widget.HorizontalScrollView) {
            final android.widget.HorizontalScrollView scroller =
                    (android.widget.HorizontalScrollView) row.getParent();
            scroller.post(() -> scroller.smoothScrollTo(
                    Math.max(0, chip.getLeft() + row.getLeft() - scroller.getPaddingStart()), 0));
        }
        return true;
    }

    private void updateCategoryChipStyles() {
        Context ctx = getContext();
        if (ctx == null) {
            return;
        }
        styleCategoryChip(ctx, mChipAll,
                mZeroOneFilterMode == ZeroOneFilteredCursorWrapper.FILTER_ALL);
        styleCategoryChip(ctx, mChipUnread,
                mZeroOneFilterMode == ZeroOneFilteredCursorWrapper.FILTER_UNREAD);
        styleCategoryChip(ctx, mChipOtp,
                mZeroOneFilterMode == ZeroOneFilteredCursorWrapper.FILTER_OTP);
        styleCategoryChip(ctx, mChipPersonal,
                mZeroOneFilterMode == ZeroOneFilteredCursorWrapper.FILTER_PERSONAL);
        styleCategoryChip(ctx, mChipSpam,
                mZeroOneFilterMode == ZeroOneFilteredCursorWrapper.FILTER_SPAM);
        styleCategoryChip(ctx, mChipVault,
                mZeroOneFilterMode == ZeroOneFilteredCursorWrapper.FILTER_VAULT);
        styleCategoryChip(ctx, mChipStarred, false);
        styleCategoryChip(ctx, mChipMarkRead, false);
    }

    private static void styleCategoryChip(
            @NonNull Context ctx, @Nullable TextView chip, boolean active) {
        if (chip == null) {
            return;
        }
        chip.setBackground(ZeroOneMessagingStyleEngine.createChipBackground(ctx, active));
        chip.setTextColor(active
                ? ZeroOneMessagingStyleEngine.getOnPrimaryContainer(ctx)
                : ZeroOneMessagingStyleEngine.getTextSecondary(ctx));
        chip.setElevation(
                ZeroOneMessagingStyleEngine.dp(ctx, ZeroOneMessagingStyleEngine.isSoftDepth(ctx) ? 2.5f : 0f));
    }

    private void applyZeroOneFilter() {
        Context ctx = getContext();
        if (ctx == null || mAdapter == null) {
            return;
        }
        Cursor displayCursor = (mArchiveMode || mForwardMessageMode)
                ? mRawCursor
                : ZeroOneFilteredCursorWrapper.wrap(
                        ctx, mRawCursor, mZeroOneFilterMode, mZeroOneSearchQuery);
        mAdapter.swapCursor(displayCursor);
        updateEmptyListUi(displayCursor == null || displayCursor.getCount() == 0);
    }

    @Override
    public void onAttach(@NonNull final Context context) {
        super.onAttach(context);
        LogUtil.v(LogUtil.BUGLE_TAG, "Attaching List");
        final Bundle arguments = getArguments();
        if (arguments != null) {
            mArchiveMode = arguments.getBoolean(BUNDLE_ARCHIVED_MODE, false);
            mForwardMessageMode = arguments.getBoolean(BUNDLE_FORWARD_MESSAGE_MODE, false);
        }
        mListBinding.bind(DataModel.get().createConversationListData(context, this, mArchiveMode));
    }


    @Override
    public void onSaveInstanceState(@NonNull final Bundle outState) {
        super.onSaveInstanceState(outState);
        if (mListState != null) {
            outState.putParcelable(SAVED_INSTANCE_STATE_LIST_VIEW_STATE_KEY, mListState);
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        // Auto-lock Private Vault when leaving the inbox
        if (mZeroOneFilterMode == ZeroOneFilteredCursorWrapper.FILTER_VAULT) {
            mZeroOneFilterMode = ZeroOneFilteredCursorWrapper.FILTER_ALL;
            updateCategoryChipStyles();
            applyZeroOneFilter();
        }
        mListState = mRecyclerView.getLayoutManager().onSaveInstanceState();
        mListBinding.getData().setScrolledToNewestConversation(false);
    }

    @Override
    public void onConversationListCursorUpdated(final ConversationListData data,
            final Cursor cursor) {
        mListBinding.ensureBound(data);
        final boolean hadCursor = mRawCursor != null;
        mRawCursor = cursor;
        applyZeroOneFilter();
        if (mListState != null && cursor != null && !hadCursor) {
            mRecyclerView.getLayoutManager().onRestoreInstanceState(mListState);
        }
    }

    @Override
    public void setBlockedParticipantsAvailable(final boolean blockedAvailable) {
        mBlockedAvailable = blockedAvailable;
        if (mShowBlockedMenuItem != null) {
            mShowBlockedMenuItem.setVisible(blockedAvailable);
        }
    }

    public void updateUi() {
        mAdapter.notifyDataSetChanged();
    }

    @Override
    public void onPrepareOptionsMenu(@NonNull final Menu menu) {
        super.onPrepareOptionsMenu(menu);
        final MenuItem startNewConversationMenuItem =
                menu.findItem(R.id.action_start_new_conversation);
        if (startNewConversationMenuItem != null) {
            // It is recommended for the Floating Action button functionality to be duplicated as a
            // menu
            AccessibilityManager accessibilityManager = (AccessibilityManager)
                    requireActivity().getSystemService(Context.ACCESSIBILITY_SERVICE);
            startNewConversationMenuItem.setVisible(accessibilityManager
                    .isTouchExplorationEnabled());
        }

        final MenuItem archive = menu.findItem(R.id.action_show_archived);
        if (archive != null) {
            archive.setVisible(true);
        }
    }

    @Override
    public void onCreateOptionsMenu(@NonNull final Menu menu,
                                    @NonNull final MenuInflater inflater) {
        if (!isAdded()) {
            // Guard against being called before we're added to the activity
            return;
        }

        mShowBlockedMenuItem = menu.findItem(R.id.action_show_blocked_contacts);
        if (mShowBlockedMenuItem != null) {
            mShowBlockedMenuItem.setVisible(mBlockedAvailable);
        }
    }

    /**
     * {@inheritDoc} from ConversationListItemView.HostInterface
     */
    @Override
    public void onConversationClicked(final ConversationListItemData conversationListItemData,
            final boolean isLongClick, final ConversationListItemView conversationView) {
        final ConversationListData listData = mListBinding.getData();
        mHost.onConversationClick(listData, conversationListItemData, isLongClick,
                conversationView);
    }

    /**
     * {@inheritDoc} from ConversationListItemView.HostInterface
     */
    @Override
    public boolean isConversationSelected(final String conversationId) {
        return mHost.isConversationSelected(conversationId);
    }

    @Override
    public boolean isSwipeAnimatable() {
        return mHost.isSwipeAnimatable();
    }

    // Show and hide empty list UI as needed with appropriate text based on view specifics
    private void updateEmptyListUi(final boolean isEmpty) {
        if (isEmpty) {
            int emptyListText;
            if (!mListBinding.getData().getHasFirstSyncCompleted()) {
                emptyListText = R.string.conversation_list_first_sync_text;
            } else if (mArchiveMode) {
                emptyListText = R.string.archived_conversation_list_empty_text;
            } else {
                emptyListText = R.string.conversation_list_empty_text;
            }
            mEmptyListMessageView.setTextHint(emptyListText);
            mEmptyListMessageView.setVisibility(View.VISIBLE);
            mEmptyListMessageView.setIsImageVisible(true);
            mEmptyListMessageView.setIsVerticallyCentered(true);
        } else {
            mEmptyListMessageView.setVisibility(View.GONE);
        }
    }

    @Override
    public List<SnackBarInteraction> getSnackBarInteractions() {
        final List<SnackBarInteraction> interactions = new ArrayList<>(1);
        final SnackBarInteraction fabInteraction =
                new SnackBarInteraction.BasicSnackBarInteraction(mStartNewConversationButton);
        interactions.add(fabInteraction);
        return interactions;
    }

    private ViewPropertyAnimator getNormalizedFabAnimator() {
        return mStartNewConversationButton.animate()
                .setInterpolator(UiUtils.DEFAULT_INTERPOLATOR)
                .setDuration(getActivity().getResources().getInteger(
                        R.integer.fab_animation_duration_ms));
    }

    public void dismissFab() {
        // To prevent clicking while animating.
        mStartNewConversationButton.setEnabled(false);
        final MarginLayoutParams lp =
                (MarginLayoutParams) mStartNewConversationButton.getLayoutParams();
        final float fabWidthWithLeftRightMargin = mStartNewConversationButton.getWidth()
                + lp.leftMargin + lp.rightMargin;
        final int direction = AccessibilityUtil.isLayoutRtl(mStartNewConversationButton) ? -1 : 1;
        getNormalizedFabAnimator().translationX(direction * fabWidthWithLeftRightMargin);
    }

    public void showFab() {
        getNormalizedFabAnimator().translationX(0).withEndAction(() -> {
            // Re-enable clicks after the animation.
            mStartNewConversationButton.setEnabled(true);
        });
    }

    @Override
    public void startFullScreenPhotoViewer(
            final Uri initialPhoto, final Rect initialPhotoBounds, final Uri photosUri) {
        UIIntents.get().launchFullScreenPhotoViewer(
                getActivity(), initialPhoto, initialPhotoBounds, photosUri);
    }

    @Override
    public void startFullScreenVideoViewer(final Uri videoUri) {
        UIIntents.get().launchFullScreenVideoViewer(getActivity(), videoUri);
    }

    @Override
    public boolean isSelectionMode() {
        return mHost != null && mHost.isSelectionMode();
    }
}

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

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Bundle;
import android.os.Parcelable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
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
import com.android.messaging.datamodel.action.UpdateConversationArchiveStatusAction;
import com.android.messaging.datamodel.binding.Binding;
import com.android.messaging.datamodel.binding.BindingBase;
import com.android.messaging.datamodel.data.ConversationListData;
import com.android.messaging.datamodel.data.ConversationListData.ConversationListDataListener;
import com.android.messaging.datamodel.data.ConversationListItemData;
import com.android.messaging.ui.SnackBarInteraction;
import com.android.messaging.ui.UIIntents;
import com.android.messaging.util.ImeUtil;
import com.android.messaging.util.LogUtil;
import com.android.messaging.util.PhoneUtils;
import com.android.messaging.zeroone.ZeroOneFilteredCursorWrapper;
import com.android.messaging.zeroone.ZeroOneLines;
import com.android.messaging.zeroone.ZeroOneMessageFinder;
import com.android.messaging.zeroone.ZeroOneMessageFinder.Hit;
import com.android.messaging.zeroone.ZeroOneMessagingPrefs;
import com.android.messaging.zeroone.ZeroOneMessagingStyleEngine;
import com.android.messaging.zeroone.ZeroOneOtpPruner;
import com.android.messaging.zeroone.ZeroOneShelfActivity;
import com.android.messaging.zeroone.ZeroOneVaultHelper;

import org.zeroone.support.appstyle.ZeroOneDock;
import org.zeroone.support.appstyle.ZeroOneDockInsets;
import org.zeroone.support.appstyle.ZeroOnePalette;
import org.zeroone.support.appstyle.ZeroOneUi;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;

/**
 * Shows the chats, with the pages beside them: codes, the vault, and what a search finds. The same
 * list is used for the archive and for choosing where to forward a message to.
 */
public class ConversationListFragment extends Fragment implements ConversationListDataListener,
        ConversationListItemView.HostInterface {
    private static final String BUNDLE_ARCHIVED_MODE = "archived_mode";
    private static final String BUNDLE_FORWARD_MESSAGE_MODE = "forward_message_mode";

    public static final int PAGE_CHATS = 0;
    public static final int PAGE_CODES = 1;
    public static final int PAGE_VAULT = 2;

    private static final int MENU_MARK_READ = 1;
    private static final int MENU_BLOCKED = 2;
    private static final int MENU_SETTINGS = 3;
    private static final int MENU_SELECT_ALL = 4;
    private static final int MENU_ADD_CONTACT = 5;
    private static final int MENU_BLOCK = 6;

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

        /** The chosen chats, or null when nothing is being chosen. */
        @Nullable
        default ConversationSelection getSelection() {
            return null;
        }

        /** What can be done with the chosen chats. */
        @Nullable
        default SelectionActions getSelectionActions() {
            return null;
        }
    }

    /** What can be done with the chosen chats. */
    public interface SelectionActions {
        void onSelectionClosed();
        void onSelectionChanged();
        void onArchiveSelected(boolean archive);
        void onMarkSelectedRead(boolean read);
        void onPinSelected();
        void onMoveSelectedToVault(boolean hide);
        void onDeleteSelected();
        void onAddSelectedContact();
        void onBlockSelected();
    }

    private ConversationListFragmentHost mHost;
    private RecyclerView mRecyclerView;
    private ConversationListAdapter mAdapter;
    @Nullable private Cursor mRawCursor;
    private int mFilter = ZeroOneFilteredCursorWrapper.FILTER_ALL;
    private int mSpamCount;

    private int mPage = PAGE_CHATS;
    private boolean mVaultOpen;
    private boolean mSearching;
    private String mWords = "";
    private int mSearchKind = ZeroOneMessageFinder.EVERYTHING;
    private int mSearchRun;

    private LinearLayout mHeader;
    private HorizontalScrollView mChipScroll;
    private LinearLayout mChips;
    private FrameLayout mNotice;
    private RecyclerView mLinesView;
    private ZeroOneLines mLines;
    private FrameLayout mEmpty;
    private FrameLayout mBottom;
    private LinearLayout mDockRow;
    private ZeroOneDock mDock;
    private LinearLayout mSelectBar;

    // Saved Instance State Data - only for temporal data which is nice to maintain but not
    // critical for correctness.
    private static final String SAVED_INSTANCE_STATE_LIST_VIEW_STATE_KEY =
            "conversationListViewState";
    private static final String SAVED_PAGE = "page";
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

    @Override
    public void onAttach(@NonNull final Context context) {
        super.onAttach(context);
        LogUtil.v(LogUtil.BUGLE_TAG, "Attaching List");
        final Bundle arguments = getArguments();
        if (arguments != null) {
            mArchiveMode = arguments.getBoolean(BUNDLE_ARCHIVED_MODE, false);
            mForwardMessageMode = arguments.getBoolean(BUNDLE_FORWARD_MESSAGE_MODE, false);
        }
        mHost = (ConversationListFragmentHost) context;
        mListBinding.bind(DataModel.get().createConversationListData(context, this, mArchiveMode));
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

        setScrolledToNewestConversationIfNeeded();
        if (getContext() != null && isInbox()) {
            ZeroOneOtpPruner.maybePruneAsync(getContext());
        }
        // What is default, starred, blocked or safe may have changed on another screen
        showList();
        render();
        refreshLines();
    }

    @Override
    public void onPause() {
        super.onPause();
        // The vault locks itself as soon as the user leaves
        if (mVaultOpen) {
            mVaultOpen = false;
            showList();
            render();
        }
        mListState = mRecyclerView.getLayoutManager().onSaveInstanceState();
        mListBinding.getData().setScrolledToNewestConversation(false);
    }

    @Override
    public void onSaveInstanceState(@NonNull final Bundle outState) {
        super.onSaveInstanceState(outState);
        if (mListState != null) {
            outState.putParcelable(SAVED_INSTANCE_STATE_LIST_VIEW_STATE_KEY, mListState);
        }
        outState.putInt(SAVED_PAGE, mPage);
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

    public void setScrolledToNewestConversationIfNeeded() {
        if (isInbox()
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

    private boolean isVaultPage() {
        return isInbox() && mPage == PAGE_VAULT;
    }

    /** Whether this is the start of the app, and not the archive or a choice. */
    private boolean isInbox() {
        return !mArchiveMode && !mForwardMessageMode;
    }

    /**
     * {@inheritDoc} from Fragment
     */
    @Override
    public View onCreateView(@NonNull final LayoutInflater inflater, final ViewGroup container,
            final Bundle savedInstanceState) {
        final Context context = requireContext();
        final FrameLayout root = new FrameLayout(context);
        root.setBackground(ZeroOneMessagingStyleEngine.createCanvasBackground(context));

        final LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        root.addView(column, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        mHeader = new LinearLayout(context);
        mHeader.setGravity(Gravity.CENTER_VERTICAL);
        mHeader.setMinimumHeight(dp(66f));
        mHeader.setPadding(dp(14f), dp(8f), dp(14f), dp(8f));
        column.addView(mHeader);

        mChips = new LinearLayout(context);
        mChipScroll = new HorizontalScrollView(context);
        mChipScroll.setClipToPadding(false);
        mChipScroll.setHorizontalScrollBarEnabled(false);
        mChipScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        mChipScroll.setPadding(dp(12f), dp(2f), dp(12f), dp(10f));
        mChipScroll.addView(mChips);
        column.addView(mChipScroll);

        mNotice = new FrameLayout(context);
        mNotice.setPadding(dp(12f), 0, dp(12f), 0);
        column.addView(mNotice);

        final FrameLayout pages = new FrameLayout(context);
        column.addView(pages, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        mRecyclerView = new RecyclerView(context);
        mRecyclerView.setId(android.R.id.list);
        mRecyclerView.setClipToPadding(false);
        pages.addView(mRecyclerView);
        mLinesView = new RecyclerView(context);
        mLinesView.setClipToPadding(false);
        mLines = ZeroOneLines.on(mLinesView);
        pages.addView(mLinesView);
        mEmpty = new FrameLayout(context);
        pages.addView(mEmpty);

        setUpList();
        buildBottom(root);

        if (savedInstanceState != null) {
            mListState = savedInstanceState.getParcelable(SAVED_INSTANCE_STATE_LIST_VIEW_STATE_KEY,
                    Parcelable.class);
            mPage = savedInstanceState.getInt(SAVED_PAGE, PAGE_CHATS);
        }

        if (mForwardMessageMode) {
            // Shown in a dialog, which has its own title and margins
            mRecyclerView.setPadding(0, 0, 0, dp(12f));
        } else {
            ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
                final Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                        | WindowInsetsCompat.Type.displayCutout());
                final Insets keyboard = insets.getInsets(WindowInsetsCompat.Type.ime());
                v.setPadding(bars.left, bars.top, bars.right,
                        Math.max(0, keyboard.bottom - bars.bottom));
                final FrameLayout.LayoutParams params =
                        (FrameLayout.LayoutParams) mBottom.getLayoutParams();
                params.setMargins(dp(14f), 0, dp(14f), dp(14f) + bars.bottom);
                mBottom.setLayoutParams(params);
                return WindowInsetsCompat.CONSUMED;
            });
            ZeroOneDockInsets.keepClearOfDock(mRecyclerView, mBottom, dp(24f), 12f);
            ZeroOneDockInsets.keepClearOfDock(mLinesView, mBottom, dp(24f), 12f);
        }

        // The root view has a non-null background, which by default is deemed by the framework
        // to be a "transition group," where all child views are animated together during an
        // activity transition. However, we want each individual items in the recycler view to
        // show explode animation themselves, so we explicitly tag the root view to be a non-group.
        ViewGroupCompat.setTransitionGroup(root, false);

        render();
        return root;
    }

    private void setUpList() {
        final Activity activity = getActivity();
        // The default behavior for default layout param generation by LinearLayoutManager is to
        // provide width and height of WRAP_CONTENT, but this is not desirable for
        // ConversationListFragment; the view in each row should be a width of MATCH_PARENT so that
        // the entire row is tappable.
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
            @Override
            public void onScrolled(@NonNull final RecyclerView recyclerView, final int dx,
                                   final int dy) {
                if (isScrolledToFirstConversation()) {
                    setScrolledToNewestConversationIfNeeded();
                } else {
                    mListBinding.getData().setScrolledToNewestConversation(false);
                }
            }
        });
        mRecyclerView.addOnItemTouchListener(new ConversationListSwipeHelper(mRecyclerView));
        mLinesView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull final RecyclerView recyclerView,
                                             final int newState) {
                if (newState == AbsListView.OnScrollListener.SCROLL_STATE_TOUCH_SCROLL) {
                    ImeUtil.get().hideImeKeyboard(getActivity(), mLinesView);
                }
            }
        });
    }

    private void buildBottom(@NonNull final FrameLayout root) {
        final Context context = requireContext();
        mBottom = new FrameLayout(context);
        mDockRow = new LinearLayout(context);
        mDockRow.setGravity(Gravity.CENTER_VERTICAL);
        mDock = new ZeroOneDock(context);
        mDock.addPage(R.drawable.ic_zo_chat, getString(R.string.zo_msg_page_chats));
        mDock.addPage(R.drawable.ic_zo_password, getString(R.string.zo_msg_page_codes));
        mDock.addPage(R.drawable.ic_zo_lock, getString(R.string.zo_msg_filter_vault));
        mDock.setListener(this::openPage);
        final LinearLayout.LayoutParams dockParams =
                new LinearLayout.LayoutParams(0, dp(64f), 1f);
        dockParams.setMarginEnd(dp(10f));
        mDockRow.addView(mDock, dockParams);
        final ImageView write = ZeroOneUi.iconButton(context, R.drawable.ic_zo_edit,
                getString(R.string.zo_msg_new_message), ZeroOnePalette.primary(context),
                ZeroOnePalette.onPrimary(context));
        write.setBackground(
                ZeroOneUi.pressable(context, ZeroOnePalette.primary(context), 22f));
        write.setElevation(dp(5f));
        write.setOnClickListener(v -> mHost.onCreateConversationClick());
        mDockRow.addView(write, new LinearLayout.LayoutParams(dp(64f), dp(64f)));
        mBottom.addView(mDockRow);

        mSelectBar = new LinearLayout(context);
        mSelectBar.setPadding(dp(5f), dp(4f), dp(5f), dp(4f));
        mSelectBar.setElevation(dp(5f));
        mSelectBar.setBackground(ZeroOneUi.shape(
                ZeroOnePalette.surfaceHigh(context), dp(30f)));
        // Taps between the buttons must not reach the list under the bar
        mSelectBar.setClickable(true);
        mBottom.addView(mSelectBar);

        final FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM);
        params.setMargins(dp(14f), 0, dp(14f), dp(14f));
        root.addView(mBottom, params);
    }

    // Moving between the pages

    private void openPage(final int page) {
        if (page == mPage) {
            if (page == PAGE_VAULT && !mVaultOpen) {
                unlockVault();
            }
            (page == PAGE_CODES ? mLinesView : mRecyclerView).scrollToPosition(0);
            return;
        }
        if (page != PAGE_VAULT) {
            mVaultOpen = false;
        }
        mPage = page;
        showList();
        render();
        refreshLines();
        if (page != PAGE_CODES) {
            mRecyclerView.scrollToPosition(0);
        }
        if (page == PAGE_VAULT) {
            unlockVault();
        }
    }

    private void unlockVault() {
        final Context context = requireContext();
        ZeroOneVaultHelper.authenticate(context, () -> {
            if (!isAdded() || mPage != PAGE_VAULT) return;
            mVaultOpen = true;
            // The vault is a place of its own; a hidden chat in the archive would be nowhere
            for (String hidden : ZeroOneMessagingPrefs.getLockedConversationIds(context)) {
                UpdateConversationArchiveStatusAction.unarchiveConversation(hidden);
            }
            showList();
            render();
        });
    }

    private void setSearching(final boolean searching) {
        mSearching = searching;
        mWords = "";
        mSearchKind = ZeroOneMessageFinder.EVERYTHING;
        if (!searching) {
            ImeUtil.get().hideImeKeyboard(getActivity(), mLinesView);
        }
        render();
        refreshLines();
    }

    /** Takes one step back inside the list. Returns false when the screen itself should close. */
    public boolean onBack() {
        if (mSearching) {
            setSearching(false);
            return true;
        }
        if (isInbox() && mPage != PAGE_CHATS) {
            openPage(PAGE_CHATS);
            return true;
        }
        if (isInbox() && mFilter != ZeroOneFilteredCursorWrapper.FILTER_ALL) {
            setFilter(ZeroOneFilteredCursorWrapper.FILTER_ALL);
            return true;
        }
        return false;
    }

    /**
     * Whether a sideways swipe starting at this screen point should move between the pages. Never
     * on a conversation row, where it archives the chat or marks it, and never on the row of chips,
     * which scrolls.
     */
    public boolean canSwipePagesAt(final float rawX, final float rawY) {
        return isAdded() && isInbox() && !mSearching && !isSelectionMode()
                && !contains(mChipScroll, rawX, rawY) && !contains(mBottom, rawX, rawY)
                && rowAt(rawX, rawY) == null;
    }

    private static boolean contains(final View view, final float rawX, final float rawY) {
        final Rect rect = new Rect();
        return view.isShown() && view.getGlobalVisibleRect(rect)
                && rect.contains((int) rawX, (int) rawY);
    }

    @Nullable
    private View rowAt(final float rawX, final float rawY) {
        if (!mRecyclerView.isShown()) return null;
        final int[] at = new int[2];
        mRecyclerView.getLocationOnScreen(at);
        return mRecyclerView.findChildViewUnder(rawX - at[0], rawY - at[1]);
    }

    /** Opens the page beside this one. The vault asks who it is, so a swipe never opens it. */
    public boolean selectAdjacentPage(final int direction) {
        final int page = mPage + direction;
        if (page < PAGE_CHATS || page > PAGE_CODES) return false;
        openPage(page);
        return true;
    }

    // What is on the screen

    /** Brings the header, the chips and the bar in line with what is shown. */
    private void render() {
        if (mHeader == null || mForwardMessageMode) {
            if (mHeader != null) {
                mHeader.setVisibility(View.GONE);
                mChipScroll.setVisibility(View.GONE);
                mBottom.setVisibility(View.GONE);
                mLinesView.setVisibility(View.GONE);
            }
            return;
        }
        final ConversationSelection selection = mHost == null ? null : mHost.getSelection();
        mHeader.removeAllViews();
        if (selection != null) {
            renderSelectionHeader(selection);
        } else if (mSearching) {
            renderSearchField();
        } else {
            renderTitle();
        }
        renderChips(selection != null);
        renderNotice(selection != null);

        final boolean lines = mSearching || (isInbox() && mPage == PAGE_CODES);
        mLinesView.setVisibility(lines ? View.VISIBLE : View.GONE);
        mRecyclerView.setVisibility(lines ? View.GONE : View.VISIBLE);

        mDock.setSelected(mPage);
        mDockRow.setVisibility(isInbox() && selection == null ? View.VISIBLE : View.GONE);
        mSelectBar.setVisibility(selection != null ? View.VISIBLE : View.GONE);
        mBottom.setVisibility(!mSearching && (isInbox() || selection != null)
                ? View.VISIBLE : View.GONE);
        if (selection != null) {
            renderSelectBar(selection);
        }
        updateEmpty();
        if (getActivity() != null && isInbox()) {
            // Hidden chats stay out of screenshots and of the list of recent apps
            if (mPage == PAGE_VAULT && mVaultOpen) {
                getActivity().getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            } else {
                getActivity().getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
            }
        }
    }

    private void renderTitle() {
        final Context context = requireContext();
        if (mArchiveMode) {
            final ImageView back = headerButton(R.drawable.ic_zo_back, R.string.zo_msg_back);
            back.setOnClickListener(v -> requireActivity().finish());
            mHeader.addView(back);
        }
        final TextView title = ZeroOneUi.text(context, getString(mArchiveMode
                        ? R.string.archived_activity_title
                        : mPage == PAGE_CODES ? R.string.zo_msg_page_codes
                                : mPage == PAGE_VAULT ? R.string.zo_msg_filter_vault
                                        : R.string.zo_msg_header_title),
                mArchiveMode ? 24f : 28f, ZeroOnePalette.textPrimary(context), true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setPadding(dp(mArchiveMode ? 14f : 6f), 0, dp(8f), 0);
        title.setAccessibilityHeading(true);
        mHeader.addView(title, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (mArchiveMode) return;
        if (mPage == PAGE_VAULT) {
            if (mVaultOpen) {
                final ImageView lock = headerButton(R.drawable.ic_zo_lock, R.string.zo_msg_vault_lock);
                lock.setOnClickListener(v -> openPage(PAGE_CHATS));
                mHeader.addView(lock);
            }
            return;
        }
        final ImageView search = headerButton(R.drawable.ic_zo_search, R.string.zo_msg_search);
        search.setOnClickListener(v -> setSearching(true));
        mHeader.addView(search);
        final ImageView more = headerButton(R.drawable.ic_zo_more, R.string.zo_msg_more);
        ((LinearLayout.LayoutParams) more.getLayoutParams()).setMarginStart(dp(8f));
        more.setOnClickListener(this::showMenu);
        mHeader.addView(more);
    }

    @NonNull
    private ImageView headerButton(final int icon, final int description) {
        final Context context = requireContext();
        return ZeroOneUi.iconButton(context, icon, getString(description),
                ZeroOnePalette.surfaceMid(context), ZeroOnePalette.textPrimary(context));
    }

    private void showMenu(@NonNull final View anchor) {
        final PopupMenu menu = new PopupMenu(requireContext(), anchor, Gravity.END);
        menu.getMenu().add(0, MENU_MARK_READ, 0, R.string.zo_msg_mark_all_read);
        if (mBlockedAvailable) {
            menu.getMenu().add(0, MENU_BLOCKED, 1, R.string.blocked_contacts_title);
        }
        menu.getMenu().add(0, MENU_SETTINGS, 2, R.string.action_settings);
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case MENU_MARK_READ:
                    markAllConversationsRead();
                    return true;
                case MENU_BLOCKED:
                    UIIntents.get().launchBlockedParticipantsActivity(requireContext());
                    return true;
                case MENU_SETTINGS:
                    UIIntents.get().launchSettingsActivity(requireContext());
                    return true;
                default:
                    return false;
            }
        });
        menu.show();
    }

    @SuppressLint("ClickableViewAccessibility")
    private void renderSearchField() {
        final Context context = requireContext();
        final LinearLayout field = new LinearLayout(context);
        field.setGravity(Gravity.CENTER_VERTICAL);
        field.setBackground(ZeroOneMessagingStyleEngine.createSearchPillBackground(context));
        final ImageView back = ZeroOneUi.iconButton(context, R.drawable.ic_zo_back,
                getString(R.string.zo_msg_back), Color.TRANSPARENT,
                ZeroOnePalette.textPrimary(context));
        back.setOnClickListener(v -> setSearching(false));
        field.addView(back, new LinearLayout.LayoutParams(dp(50f), dp(52f)));

        final EditText input = new EditText(context);
        input.setBackground(null);
        input.setHint(R.string.zo_msg_search_hint);
        input.setText(mWords);
        input.setSelection(mWords.length());
        input.setTextSize(16.5f);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setTextColor(ZeroOnePalette.textPrimary(context));
        input.setHintTextColor(ZeroOnePalette.textSecondary(context));
        field.addView(input, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        final ImageView clear = ZeroOneUi.iconButton(context, R.drawable.ic_zo_close,
                getString(R.string.zo_msg_search_clear), Color.TRANSPARENT,
                ZeroOnePalette.textSecondary(context));
        clear.setVisibility(mWords.isEmpty() ? View.GONE : View.VISIBLE);
        clear.setOnClickListener(v -> input.setText(""));
        field.addView(clear, new LinearLayout.LayoutParams(dp(50f), dp(52f)));

        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                mWords = s.toString().trim();
                clear.setVisibility(s.length() == 0 ? View.GONE : View.VISIBLE);
                refreshLines();
            }
        });
        input.setOnEditorActionListener((v, action, event) -> {
            ImeUtil.get().hideImeKeyboard(getActivity(), input);
            return true;
        });
        mHeader.addView(field, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52f)));
        input.requestFocus();
        input.post(() -> {
            final InputMethodManager keyboard = context.getSystemService(InputMethodManager.class);
            if (keyboard != null && input.isAttachedToWindow() && mWords.isEmpty()) {
                keyboard.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
            }
        });
    }

    private void renderSelectionHeader(@NonNull final ConversationSelection selection) {
        final Context context = requireContext();
        final SelectionActions actions = mHost.getSelectionActions();
        final ImageView close = headerButton(R.drawable.ic_zo_close, android.R.string.cancel);
        close.setOnClickListener(v -> actions.onSelectionClosed());
        mHeader.addView(close);
        final TextView title = ZeroOneUi.text(context,
                getString(R.string.zo_msg_selected, selection.size()), 22f,
                ZeroOnePalette.textPrimary(context), true);
        title.setPadding(dp(14f), 0, dp(8f), 0);
        title.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        mHeader.addView(title, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final ImageView more = headerButton(R.drawable.ic_zo_more, R.string.zo_msg_more);
        more.setOnClickListener(anchor -> {
            final PopupMenu menu = new PopupMenu(context, anchor, Gravity.END);
            menu.getMenu().add(0, MENU_SELECT_ALL, 0, R.string.zo_msg_select_all);
            final ConversationSelection.Chat chat = selection.single();
            if (chat != null && !chat.isGroup) {
                if (TextUtils.isEmpty(chat.lookupKey)) {
                    menu.getMenu().add(0, MENU_ADD_CONTACT, 1, R.string.action_add_contact);
                }
                if (chat.number != null && !mListBinding.getData().getBlockedParticipants()
                        .contains(chat.number)) {
                    menu.getMenu().add(0, MENU_BLOCK, 2, R.string.action_block);
                }
            }
            menu.setOnMenuItemClickListener(item -> {
                switch (item.getItemId()) {
                    case MENU_SELECT_ALL:
                        selectAll(selection);
                        actions.onSelectionChanged();
                        return true;
                    case MENU_ADD_CONTACT:
                        actions.onAddSelectedContact();
                        return true;
                    case MENU_BLOCK:
                        actions.onBlockSelected();
                        return true;
                    default:
                        return false;
                }
            });
            menu.show();
        });
        mHeader.addView(more);
    }

    private void selectAll(@NonNull final ConversationSelection selection) {
        final Cursor cursor = mAdapter.getCursor();
        if (cursor == null || cursor.isClosed()) return;
        for (int i = 0; i < cursor.getCount(); i++) {
            if (!cursor.moveToPosition(i)) continue;
            final ConversationListItemData item = new ConversationListItemData();
            item.bind(cursor);
            selection.add(item);
        }
    }

    private void renderSelectBar(@NonNull final ConversationSelection selection) {
        final Context context = requireContext();
        final SelectionActions actions = mHost.getSelectionActions();
        mSelectBar.removeAllViews();
        final boolean vault = isInbox() && mPage == PAGE_VAULT;
        final boolean read = selection.allRead();
        if (!vault) {
            addAction(mArchiveMode ? R.drawable.ic_zo_unarchive : R.drawable.ic_zo_archive,
                    mArchiveMode ? R.string.zo_msg_put_back : R.string.action_archive, false,
                    () -> actions.onArchiveSelected(!mArchiveMode));
        }
        addAction(read ? R.drawable.ic_zo_mark_unread : R.drawable.ic_zo_mark_read,
                read ? R.string.zo_msg_filter_unread : R.string.zo_msg_read, false,
                () -> actions.onMarkSelectedRead(!read));
        if (!mArchiveMode) {
            boolean pinned = true;
            for (ConversationSelection.Chat chat : selection.chats()) {
                pinned &= ZeroOneMessagingPrefs.isConversationPinned(context, chat.conversationId);
            }
            addAction(R.drawable.ic_zo_pin,
                    pinned ? R.string.zo_msg_unpin : R.string.zo_msg_pin, false,
                    actions::onPinSelected);
        }
        addAction(vault ? R.drawable.ic_zo_lock_open : R.drawable.ic_zo_lock,
                vault ? R.string.zo_msg_vault_take_out : R.string.zo_msg_filter_vault, false,
                () -> actions.onMoveSelectedToVault(!vault));
        addAction(R.drawable.ic_zo_delete, R.string.action_delete, true,
                actions::onDeleteSelected);
    }

    private void addAction(final int icon, final int label, final boolean danger,
            @NonNull final Runnable action) {
        final Context context = requireContext();
        mSelectBar.addView(ZeroOneUi.tile(context, icon, getString(label), Color.TRANSPARENT,
                danger ? ZeroOnePalette.danger(context) : ZeroOnePalette.textPrimary(context),
                v -> action.run()), new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    }

    private void renderChips(final boolean selecting) {
        final boolean shown = !selecting && isInbox() && (mSearching || mPage == PAGE_CHATS);
        mChipScroll.setVisibility(shown ? View.VISIBLE : View.GONE);
        mChips.removeAllViews();
        if (!shown) return;
        final Context context = requireContext();
        if (mSearching) {
            addSearchChip(R.string.zo_msg_search_everything, ZeroOneMessageFinder.EVERYTHING);
            addSearchChip(R.string.zo_msg_search_links, ZeroOneMessageFinder.LINKS);
            addSearchChip(R.string.zo_msg_search_pictures, ZeroOneMessageFinder.PICTURES);
            addSearchChip(R.string.zo_msg_search_places, ZeroOneMessageFinder.PLACES);
            return;
        }
        addChip(getString(R.string.zo_msg_filter_all),
                mFilter == ZeroOneFilteredCursorWrapper.FILTER_ALL,
                () -> setFilter(ZeroOneFilteredCursorWrapper.FILTER_ALL));
        addChip(getString(R.string.zo_msg_filter_unread),
                mFilter == ZeroOneFilteredCursorWrapper.FILTER_UNREAD,
                () -> setFilter(ZeroOneFilteredCursorWrapper.FILTER_UNREAD));
        addChip(getString(R.string.zo_msg_starred_short), false,
                () -> openShelf(ZeroOneShelfActivity.STARRED));
        addChip(getString(R.string.archived_activity_title), false,
                () -> UIIntents.get().launchArchivedConversationsActivity(context));
        final String spam = getString(R.string.zo_msg_filter_spam);
        addChip(mSpamCount > 0 ? spam + "  " + mSpamCount : spam, false,
                () -> openShelf(ZeroOneShelfActivity.SPAM));
        final int waiting = ZeroOneMessagingPrefs.getScheduledSmsList(context).size();
        final String scheduled = getString(R.string.zo_msg_scheduled_short);
        addChip(waiting > 0 ? scheduled + "  " + waiting : scheduled, false,
                () -> openShelf(ZeroOneShelfActivity.SCHEDULED));
    }

    private void openShelf(final int kind) {
        startActivity(ZeroOneShelfActivity.intent(requireContext(), kind));
    }

    private void addSearchChip(final int name, final int kind) {
        addChip(getString(name), mSearchKind == kind, () -> {
            mSearchKind = kind;
            renderChips(false);
            refreshLines();
        });
    }

    private void addChip(@NonNull final CharSequence name, final boolean active,
            @NonNull final Runnable action) {
        final Context context = requireContext();
        final TextView chip = ZeroOneUi.text(context, name, 14.5f, active
                ? ZeroOnePalette.onPrimaryContainer(context)
                : ZeroOnePalette.textPrimary(context), true);
        chip.setGravity(Gravity.CENTER);
        chip.setMinHeight(dp(40f));
        chip.setPadding(dp(17f), 0, dp(17f), 0);
        chip.setBackground(ZeroOneMessagingStyleEngine.createChipBackground(context, active));
        chip.setSelected(active);
        chip.setFocusable(true);
        chip.setOnClickListener(v -> action.run());
        final LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMarginEnd(dp(8f));
        mChips.addView(chip, params);
    }

    /** Says above the list what the user should know about it. */
    private void renderNotice(final boolean selecting) {
        final Context context = requireContext();
        mNotice.removeAllViews();
        if (selecting || mSearching || !isInbox()) return;
        if (mPage == PAGE_VAULT) {
            if (mVaultOpen) {
                mNotice.addView(ZeroOneUi.row(context, R.drawable.ic_zo_lock,
                        getString(R.string.zo_msg_vault_hidden_title),
                        getString(R.string.zo_msg_vault_hidden_text), null, null));
            }
        } else if (mPage == PAGE_CHATS && !PhoneUtils.getDefault().isDefaultSmsApp()
                && hasChats()) {
            mNotice.addView(ZeroOneUi.row(context, R.drawable.ic_zo_sms_failed,
                    getString(R.string.zo_msg_not_default_title),
                    getString(R.string.zo_msg_not_default_short),
                    ZeroOneLines.pill(context, getString(R.string.zo_msg_not_default_use), null,
                            v -> becomeDefault()), null));
        }
    }

    private void becomeDefault() {
        final Activity activity = requireActivity();
        final Intent intent = UIIntents.get().getChangeDefaultSmsAppIntent(activity);
        activity.startActivityForResult(intent, 0);
    }

    // The list

    private void setFilter(final int filter) {
        mFilter = filter;
        showList();
        renderChips(false);
        mRecyclerView.scrollToPosition(0);
    }

    private void showList() {
        final Context context = getContext();
        if (context == null || mAdapter == null) return;
        final int filter = !isInbox() ? ZeroOneFilteredCursorWrapper.FILTER_VISIBLE
                : mPage == PAGE_VAULT ? ZeroOneFilteredCursorWrapper.FILTER_VAULT : mFilter;
        final Cursor cursor = isInbox() && mPage == PAGE_VAULT && !mVaultOpen ? null
                : ZeroOneFilteredCursorWrapper.wrap(context, mRawCursor, filter);
        if (filter <= ZeroOneFilteredCursorWrapper.FILTER_UNREAD
                && cursor instanceof ZeroOneFilteredCursorWrapper) {
            mSpamCount = ((ZeroOneFilteredCursorWrapper) cursor).getSpamCount();
        }
        mAdapter.swapCursor(cursor);
        updateEmpty();
    }

    private boolean hasChats() {
        return mAdapter != null && mAdapter.getItemCount() > 0;
    }

    @Override
    public void onConversationListCursorUpdated(final ConversationListData data,
            final Cursor cursor) {
        mListBinding.ensureBound(data);
        final boolean hadCursor = mRawCursor != null;
        final int spam = mSpamCount;
        mRawCursor = cursor;
        showList();
        if (mListState != null && cursor != null && !hadCursor) {
            mRecyclerView.getLayoutManager().onRestoreInstanceState(mListState);
        }
        if (!mSearching && !isSelectionMode() && (spam != mSpamCount || !hadCursor)) {
            render();
        }
        if (mSearching || mPage == PAGE_CODES) {
            refreshLines();
        }
    }

    @Override
    public void setBlockedParticipantsAvailable(final boolean blockedAvailable) {
        mBlockedAvailable = blockedAvailable;
    }

    /** Shows the chats and the bars again after the selection changed. */
    public void updateUi() {
        mAdapter.notifyDataSetChanged();
        render();
    }

    /** Shows the list again after chats were pinned or hidden, which the database does not know. */
    public void onPlacesChanged() {
        showList();
        render();
    }

    private void updateEmpty() {
        if (mEmpty == null) return;
        mEmpty.removeAllViews();
        final Context context = getContext();
        final boolean lines = mSearching || (isInbox() && mPage == PAGE_CODES);
        if (context == null || lines || hasChats() || (mRawCursor == null && !isVaultPage())) {
            mEmpty.setVisibility(View.GONE);
            return;
        }
        mEmpty.setVisibility(View.VISIBLE);
        final View page;
        if (isVaultPage()) {
            page = mVaultOpen
                    ? empty(R.drawable.ic_zo_lock, R.string.zo_msg_vault_none,
                            R.string.zo_msg_vault_none_text, 0, null)
                    : empty(R.drawable.ic_zo_lock, R.string.zo_msg_vault_locked,
                            R.string.zo_msg_vault_prompt_subtitle, R.string.zo_msg_vault_unlock,
                            this::unlockVault);
        } else if (!mListBinding.getData().getHasFirstSyncCompleted()) {
            page = empty(R.drawable.ic_zo_chat, 0, R.string.conversation_list_first_sync_text, 0,
                    null);
        } else if (mArchiveMode) {
            page = empty(R.drawable.ic_zo_archive, R.string.zo_msg_archive_none,
                    R.string.zo_msg_archive_none_text, 0, null);
        } else if (mForwardMessageMode) {
            page = empty(R.drawable.ic_zo_chat, R.string.zo_msg_none, 0, 0, null);
        } else if (!PhoneUtils.getDefault().isDefaultSmsApp()) {
            page = empty(R.drawable.ic_zo_sms_failed, R.string.zo_msg_not_default_title,
                    R.string.zo_msg_not_default_text, R.string.zo_msg_not_default_use,
                    this::becomeDefault);
        } else if (mFilter == ZeroOneFilteredCursorWrapper.FILTER_UNREAD) {
            page = empty(R.drawable.ic_zo_mark_read, R.string.zo_msg_all_read, 0, 0, null);
        } else {
            page = empty(R.drawable.ic_zo_chat, R.string.zo_msg_none, R.string.zo_msg_none_text,
                    R.string.zo_msg_new_message, () -> mHost.onCreateConversationClick());
        }
        mEmpty.addView(page);
    }

    @NonNull
    private View empty(final int icon, final int title, final int text, final int action,
            @Nullable final Runnable run) {
        return ZeroOneUi.empty(requireContext(), icon, title == 0 ? "" : getString(title),
                text == 0 ? null : getString(text), action == 0 ? null : getString(action),
                v -> run.run());
    }

    // Codes, and what a search finds

    private void refreshLines() {
        final boolean codes = !mSearching && isInbox() && mPage == PAGE_CODES;
        if (!mSearching && !codes) {
            mLines.show(Collections.emptyList());
            return;
        }
        final Context app = requireContext().getApplicationContext();
        final int run = ++mSearchRun;
        final String words = mWords;
        final int kind = mSearchKind;
        ZeroOneMessageFinder.run(
                () -> run != mSearchRun ? null
                        : codes ? ZeroOneMessageFinder.codes(app)
                                : ZeroOneMessageFinder.search(app, words, kind),
                hits -> {
                    if (hits == null || run != mSearchRun || !isAdded()) return;
                    showLines(hits, codes, words, kind);
                });
    }

    private void showLines(@NonNull final List<Hit> hits, final boolean codes,
            @NonNull final String words, final int kind) {
        final Context context = requireContext();
        List<Function<Context, View>> lines = new ArrayList<>();
        if (codes) {
            lines.addAll(ZeroOneLines.codes(context, hits, this::openHit));
            if (lines.isEmpty()) {
                lines.add(c -> roomy(ZeroOneUi.empty(c, R.drawable.ic_zo_password,
                        getString(R.string.zo_msg_codes_none),
                        getString(R.string.zo_msg_codes_none_text), null, null)));
            }
        } else {
            for (Hit hit : hits) {
                lines.add(c -> ZeroOneLines.message(c, hit, words, () -> openHit(hit)));
            }
            if (lines.isEmpty()) {
                final boolean nothingAsked =
                        words.isEmpty() && kind == ZeroOneMessageFinder.EVERYTHING;
                lines.add(c -> roomy(ZeroOneUi.empty(c, R.drawable.ic_zo_search,
                        getString(nothingAsked
                                ? R.string.zo_msg_search_start : R.string.zo_msg_search_none),
                        nothingAsked ? getString(R.string.zo_msg_search_start_text) : null,
                        null, null)));
            }
        }
        mLines.show(lines);
    }

    @NonNull
    private View roomy(@NonNull final LinearLayout empty) {
        empty.setPadding(empty.getPaddingLeft(), dp(72f), empty.getPaddingRight(), dp(24f));
        return empty;
    }

    private void openHit(@NonNull final Hit hit) {
        ZeroOneMessageFinder.run(() -> ZeroOneMessageFinder.position(hit), position -> {
            final Activity activity = getActivity();
            if (activity == null || activity.isFinishing()) return;
            final Intent intent = UIIntents.get().getIntentForConversationActivity(
                    activity, hit.conversationId, null);
            if (position != null && position >= 0) {
                intent.putExtra(UIIntents.UI_INTENT_EXTRA_MESSAGE_POSITION, position.intValue());
            }
            activity.startActivity(intent);
        });
    }

    private void markAllConversationsRead() {
        int marked = 0;
        final Cursor cursor = mRawCursor;
        if (cursor != null && !cursor.isClosed()) {
            final ConversationListItemData item = new ConversationListItemData();
            final int savedPos = cursor.getPosition();
            for (int i = 0; i < cursor.getCount(); i++) {
                if (!cursor.moveToPosition(i)) continue;
                item.bind(cursor);
                if (!item.getIsRead() && !TextUtils.isEmpty(item.getConversationId())) {
                    MarkAsReadAction.markAsRead(item.getConversationId());
                    marked++;
                }
            }
            cursor.moveToPosition(savedPos);
        }
        Toast.makeText(requireContext(), marked > 0
                ? getString(R.string.zo_msg_marked_all_read, marked)
                : getString(R.string.zo_msg_none_unread), Toast.LENGTH_SHORT).show();
    }

    // From the rows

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
        // Archiving a hidden chat would take it out of sight without saying where to
        return mHost.isSwipeAnimatable() && !(isInbox() && mPage == PAGE_VAULT);
    }

    @Override
    public List<SnackBarInteraction> getSnackBarInteractions() {
        return Collections.emptyList();
    }

    @Override
    public View getSnackBarAnchor() {
        return mBottom != null && mBottom.isShown() ? mBottom : null;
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

    private int dp(final float value) {
        return ZeroOneUi.dp(requireContext(), value);
    }
}

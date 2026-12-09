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

import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;

import androidx.annotation.NonNull;
import androidx.appcompat.app.ActionBar;

import com.android.messaging.R;
import com.android.messaging.ui.UIIntents;
import com.android.messaging.util.Trace;
import com.android.messaging.zeroone.ZeroOneMessagingPrefs;
import com.android.messaging.zeroone.ZeroOneMessagingStyleEngine;

import org.zeroone.support.appstyle.ZeroOneTabSwipe;

public class ConversationListActivity extends AbstractConversationListActivity {

    private String mAppliedUiStyle;
    private boolean mAppliedAmoledDark;
    private ZeroOneTabSwipe mCategorySwipe;
    private float mSwipeDownX;
    private float mSwipeDownY;

    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        Trace.beginSection("ConversationListActivity.onCreate");
        setTheme(R.style.BugleTheme_ConversationListActivity);
        mAppliedUiStyle = ZeroOneMessagingPrefs.getUiStyle(this);
        mAppliedAmoledDark = ZeroOneMessagingStyleEngine.isAmoled(this);
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(ZeroOneMessagingStyleEngine.getCanvasColor(this));
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        mConversationListFragment = ConversationListFragment.createConversationListFragment(null);
        getSupportFragmentManager()
                .beginTransaction()
                .add(android.R.id.content, mConversationListFragment)
                .commit();
        mCategorySwipe = new ZeroOneTabSwipe(this, new ZeroOneTabSwipe.Callback() {
            @Override
            public boolean isSwipeEnabled() {
                return canSwipeCategories();
            }

            @Override
            public boolean onSwipe(int direction) {
                return mConversationListFragment != null
                        && mConversationListFragment.selectAdjacentCategory(direction);
            }
        });
        Trace.endSection();
        invalidateActionBar();
    }

    /**
     * A sideways swipe outside the conversation rows moves between the category chips. On a
     * row, the swipe is left to swipe-to-archive.
     */
    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
            mSwipeDownX = ev.getRawX();
            mSwipeDownY = ev.getRawY();
        }
        if (mCategorySwipe != null && mCategorySwipe.onDispatchTouchEvent(ev)) {
            return true;
        }
        return super.dispatchTouchEvent(ev);
    }

    private boolean canSwipeCategories() {
        try {
            return !isFinishing() && !isDestroyed()
                    && mConversationListFragment != null
                    && mConversationListFragment.canSwipeCategoriesAt(mSwipeDownX, mSwipeDownY);
        } catch (RuntimeException e) {
            return false;
        }
    }

    @Override
    protected void updateActionBar(final ActionBar actionBar) {
        actionBar.setTitle(getString(R.string.app_name));
        actionBar.setDisplayShowTitleEnabled(true);
        actionBar.setDisplayHomeAsUpEnabled(false);
        actionBar.setNavigationMode(ActionBar.NAVIGATION_MODE_STANDARD);
        actionBar.setElevation(0f);
        actionBar.setBackgroundDrawable(new ColorDrawable(
                ZeroOneMessagingStyleEngine.getCanvasColor(this)));
        actionBar.hide();
        super.updateActionBar(actionBar);
    }

    @Override
    public void onResume() {
        super.onResume();
        String currentStyle = ZeroOneMessagingPrefs.getUiStyle(this);
        boolean currentAmoled = ZeroOneMessagingStyleEngine.isAmoled(this);
        if (!currentStyle.equals(mAppliedUiStyle) || currentAmoled != mAppliedAmoledDark) {
            mAppliedUiStyle = currentStyle;
            mAppliedAmoledDark = currentAmoled;
            recreate();
            return;
        }
        // Invalidate the menu as items that are based on settings may have changed
        // while not in the app (e.g. Talkback enabled/disable affects new conversation
        // button)
        supportInvalidateOptionsMenu();
    }

    @Override
    public void onBackPressed() {
        if (isInConversationListSelectMode()) {
            exitMultiSelectState();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    public boolean onCreateOptionsMenu(final Menu menu) {
        if (super.onCreateOptionsMenu(menu)) {
            return true;
        }
        getMenuInflater().inflate(R.menu.conversation_list_fragment_menu, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull final MenuItem menuItem) {
        int itemId = menuItem.getItemId();
        if (itemId == R.id.action_start_new_conversation) {
            onActionBarStartNewConversation();
            return true;
        } else if (itemId == R.id.action_settings) {
            onActionBarSettings();
            return true;
        } else if (itemId == R.id.action_show_archived) {
            onActionBarArchived();
            return true;
        } else if (itemId == R.id.action_show_blocked_contacts) {
            onActionBarBlockedParticipants();
            return true;
        }
        return super.onOptionsItemSelected(menuItem);
    }

    @Override
    public void onActionBarHome() {
        exitMultiSelectState();
    }

    public void onActionBarStartNewConversation() {
        UIIntents.get().launchCreateNewConversationActivity(this, null);
    }

    public void onActionBarSettings() {
        UIIntents.get().launchSettingsActivity(this);
    }

    public void onActionBarBlockedParticipants() {
        UIIntents.get().launchBlockedParticipantsActivity(this);
    }

    public void onActionBarArchived() {
        UIIntents.get().launchArchivedConversationsActivity(this);
    }

    @Override
    public boolean isSwipeAnimatable() {
        return !isInConversationListSelectMode();
    }

    @Override
    public void onWindowFocusChanged(final boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        // When the screen is turned on, the last used activity gets resumed, but it gets
        // window focus only after the lock screen is unlocked.
        if (hasFocus && mConversationListFragment != null) {
            mConversationListFragment.setScrolledToNewestConversationIfNeeded();
        }
    }
}

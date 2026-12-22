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
import android.os.Bundle;
import android.view.MotionEvent;

import androidx.appcompat.app.ActionBar;

import com.android.messaging.R;
import com.android.messaging.util.Trace;
import com.android.messaging.zeroone.ZeroOneMessagingPrefs;
import com.android.messaging.zeroone.ZeroOneMessagingStyleEngine;

import org.zeroone.support.appstyle.ZeroOneTabSwipe;

public class ConversationListActivity extends AbstractConversationListActivity {

    private String mAppliedUiStyle;
    private boolean mAppliedAmoledDark;
    private ZeroOneTabSwipe mPageSwipe;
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
        mPageSwipe = new ZeroOneTabSwipe(this, new ZeroOneTabSwipe.Callback() {
            @Override
            public boolean isSwipeEnabled() {
                return canSwipePages();
            }

            @Override
            public boolean onSwipe(int direction) {
                return mConversationListFragment != null
                        && mConversationListFragment.selectAdjacentPage(direction);
            }
        });
        Trace.endSection();
        invalidateActionBar();
    }

    /**
     * A sideways swipe outside the conversation rows moves between the pages. On a row, the swipe
     * belongs to the chat.
     */
    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
            mSwipeDownX = ev.getRawX();
            mSwipeDownY = ev.getRawY();
        }
        if (mPageSwipe != null && mPageSwipe.onDispatchTouchEvent(ev)) {
            return true;
        }
        return super.dispatchTouchEvent(ev);
    }

    private boolean canSwipePages() {
        try {
            return !isFinishing() && !isDestroyed()
                    && mConversationListFragment != null
                    && mConversationListFragment.canSwipePagesAt(mSwipeDownX, mSwipeDownY);
        } catch (RuntimeException e) {
            return false;
        }
    }

    @Override
    protected void updateActionBar(final ActionBar actionBar) {
        actionBar.setTitle(getString(R.string.app_name));
        super.updateActionBar(actionBar);
        actionBar.hide();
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
    }

    @Override
    public boolean isSwipeAnimatable() {
        return !isSelectionMode();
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

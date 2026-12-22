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

import android.os.Bundle;

import androidx.appcompat.app.ActionBar;


public class ArchivedConversationListActivity extends AbstractConversationListActivity {

    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        mConversationListFragment =
                ConversationListFragment.createArchivedConversationListFragment();
        getSupportFragmentManager()
                .beginTransaction()
                .add(android.R.id.content, mConversationListFragment)
                .commit();
        invalidateActionBar();
    }

    @Override
    protected void updateActionBar(ActionBar actionBar) {
        // The list has its own header; the title is for the list of recent apps
        super.updateActionBar(actionBar);
        actionBar.hide();
    }

    @Override
    public boolean isSwipeAnimatable() {
        return !isSelectionMode();
    }
}

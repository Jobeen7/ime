// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime

import com.jobeen.ime.ui.screen.GROUP_AI_INSTRUCTIONS
import com.jobeen.ime.ui.screen.GROUP_AI_PREFIX
import com.jobeen.ime.ui.screen.GROUP_AI_PROVIDERS
import com.jobeen.ime.ui.screen.GROUP_AI_SYSTEM_PROMPTS
import com.jobeen.ime.ui.screen.GROUP_AI_USER_PROMPTS
import com.jobeen.ime.ui.screen.GROUP_CANDIDATE_CONTENT
import com.jobeen.ime.ui.screen.GROUP_CANDIDATE_WINDOW
import com.jobeen.ime.ui.screen.defaultExpanded
import org.junit.Assert.assertTrue
import org.junit.Test

/** 折叠已取消（2026-11-30 他令）：全部组默认展开。 */
class SettingsGroupDefaultsTest {

    @Test
    fun candidateContentGroup_defaultsExpanded() {
        assertTrue(defaultExpanded(GROUP_CANDIDATE_CONTENT))
    }

    @Test
    fun candidateWindowGroup_defaultsExpanded() {
        assertTrue(defaultExpanded(GROUP_CANDIDATE_WINDOW))
    }

    @Test
    fun aiProvidersGroup_defaultsExpanded() {
        assertTrue(defaultExpanded(GROUP_AI_PROVIDERS))
    }

    @Test
    fun aiInstructionsGroup_defaultsExpanded() {
        assertTrue(defaultExpanded(GROUP_AI_INSTRUCTIONS))
    }

    @Test
    fun aiSystemPromptsGroup_defaultsExpanded() {
        assertTrue(defaultExpanded(GROUP_AI_SYSTEM_PROMPTS))
    }

    @Test
    fun aiUserPromptsGroup_defaultsExpanded() {
        assertTrue(defaultExpanded(GROUP_AI_USER_PROMPTS))
    }

    @Test
    fun aiPrefixGroup_defaultsExpanded() {
        assertTrue(defaultExpanded(GROUP_AI_PREFIX))
    }

    @Test
    fun unknownGroup_defaultsExpanded() {
        assertTrue(defaultExpanded("no_such_group"))
    }
}

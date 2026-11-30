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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** S11 折叠分组默认展开态：候选窗口显示组与 AI 提示词组默认收，其余默认展。 */
class SettingsGroupDefaultsTest {

    @Test
    fun candidateContentGroup_defaultsExpanded() {
        assertTrue(defaultExpanded(GROUP_CANDIDATE_CONTENT))
    }

    @Test
    fun candidateWindowGroup_defaultsCollapsed() {
        assertFalse(defaultExpanded(GROUP_CANDIDATE_WINDOW))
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
    fun aiSystemPromptsGroup_defaultsCollapsed() {
        assertFalse(defaultExpanded(GROUP_AI_SYSTEM_PROMPTS))
    }

    @Test
    fun aiUserPromptsGroup_defaultsCollapsed() {
        assertFalse(defaultExpanded(GROUP_AI_USER_PROMPTS))
    }

    @Test
    fun aiPrefixGroup_defaultsCollapsed() {
        assertFalse(defaultExpanded(GROUP_AI_PREFIX))
    }

    @Test
    fun unknownGroup_defaultsExpanded() {
        assertTrue(defaultExpanded("no_such_group"))
    }
}

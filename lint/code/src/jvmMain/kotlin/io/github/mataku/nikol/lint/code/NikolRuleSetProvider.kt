package io.github.mataku.nikol.lint.code

import dev.detekt.api.RuleName
import dev.detekt.api.RuleSet
import dev.detekt.api.RuleSetId
import dev.detekt.api.RuleSetProvider

class NikolRuleSetProvider : RuleSetProvider {
  override val ruleSetId = RuleSetId("nikol")

  override fun instance() = RuleSet(
    ruleSetId,
    mapOf(
      RuleName("AgentSetup") to ::AgentSetup,
      RuleName("ClickTwiceConfirmation") to ::ClickTwiceConfirmation,
      RuleName("ContinuousAnimation") to ::ContinuousAnimation,
      RuleName("ForbiddenApi") to ::ForbiddenApi,
      RuleName("FormButtonLabel") to ::FormButtonLabel,
      RuleName("JUnit4Api") to ::JUnit4Api,
      RuleName("LinkFollowingDelete") to ::LinkFollowingDelete,
      RuleName("PlatformApi") to ::PlatformApi,
      RuleName("PlatformPath") to ::PlatformPath,
      RuleName("SleepCall") to ::SleepCall,
      RuleName("SpacingLiteral") to ::SpacingLiteral,
      RuleName("TestReturnType") to ::TestReturnType,
      RuleName("UiWaitTimeout") to ::UiWaitTimeout,
    ),
  )
}

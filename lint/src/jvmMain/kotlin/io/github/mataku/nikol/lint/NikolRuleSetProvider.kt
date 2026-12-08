package io.github.mataku.nikol.lint

import dev.detekt.api.RuleName
import dev.detekt.api.RuleSet
import dev.detekt.api.RuleSetId
import dev.detekt.api.RuleSetProvider

class NikolRuleSetProvider : RuleSetProvider {
  override val ruleSetId = RuleSetId("nikol")

  override fun instance() = RuleSet(
    ruleSetId,
    mapOf(
      RuleName("ClickTwiceConfirmation") to ::ClickTwiceConfirmation,
      RuleName("ComposableParameterType") to ::ComposableParameterType,
      RuleName("ContinuousAnimation") to ::ContinuousAnimation,
      RuleName("ForbiddenApi") to ::ForbiddenApi,
      RuleName("FormButtonLabel") to ::FormButtonLabel,
      RuleName("ModulePackage") to ::ModulePackage,
      RuleName("PlatformApi") to ::PlatformApi,
      RuleName("PlatformPath") to ::PlatformPath,
      RuleName("SleepCall") to ::SleepCall,
      RuleName("SpacingLiteral") to ::SpacingLiteral,
    ),
  )
}

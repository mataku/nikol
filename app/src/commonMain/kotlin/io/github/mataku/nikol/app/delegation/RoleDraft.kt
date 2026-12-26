package io.github.mataku.nikol.app.delegation

/** A role being added or edited in the settings' sheet: [shown] is what the sheet opened with, [fields] what the user has typed. */
data class RoleDraft(val name: String, val isNew: Boolean, val shown: RoleFields, val fields: RoleFields) {
  /** Null when the draft can be saved, or else what is wrong, for the sheet. */
  fun problem(taken: Set<String>): String? {
    if (isNew) {
      if (name.isBlank()) return "name the role"
      if (!isWorkerRoleName(name)) return "a role's name is lowercase letters, digits and -, and not orchestrator or project"
      if (name in taken) return "$name.md already exists"
    }
    return roleFieldsProblem(cleaned(fields))
  }

  // Only what the user changed, applied to the fields as the file has them when it is written: a field edited elsewhere since stays.
  fun change(now: RoleFields): RoleFields {
    val typed = cleaned(fields)
    val opened = cleaned(shown)
    return RoleFields(
      agent = if (typed.agent != opened.agent) typed.agent else now.agent,
      model = if (typed.model != opened.model) typed.model else now.model,
      effort = if (typed.effort != opened.effort) typed.effort else now.effort,
      description = if (typed.description != opened.description) typed.description else now.description,
    )
  }

  companion object {
    fun new(): RoleDraft = RoleDraft("", isNew = true, RoleFields(), RoleFields())

    fun edit(name: String, fields: RoleFields): RoleDraft = RoleDraft(name, isNew = false, fields, fields)

    private fun cleaned(fields: RoleFields) = RoleFields(
      fields.agent?.trim()?.ifEmpty { null },
      fields.model?.trim()?.ifEmpty { null },
      fields.effort?.trim()?.ifEmpty { null },
      fields.description?.trim()?.ifEmpty { null },
    )
  }
}

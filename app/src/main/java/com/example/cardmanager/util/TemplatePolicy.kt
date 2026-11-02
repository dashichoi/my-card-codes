package com.example.cardmanager.util

import com.example.cardmanager.data.CardTemplate

/** A shared row is configuration, never a stock type. Empty overrides remain empty. */
object TemplatePolicy {
    const val SHARED = "__shared_template__"

    fun resolve(local: CardTemplate, shared: CardTemplate?): CardTemplate {
        if (shared == null || local.type == SHARED) return local
        return local.copy(
            content = if (local.inheritContent) shared.content else local.content,
            tutorialUrl = if (local.inheritTutorial) shared.tutorialUrl else local.tutorialUrl,
            disclaimer = if (local.inheritDisclaimer) shared.disclaimer else local.disclaimer
        )
    }

    /** Keep imported effective text if a merge retains a different local shared template. */
    fun forMerge(imported: CardTemplate, sourceShared: CardTemplate?, targetShared: CardTemplate?): CardTemplate {
        if (imported.type == SHARED) return imported
        val effective = resolve(imported, sourceShared)
        val contentConflict = imported.inheritContent && (sourceShared == null || sourceShared.content != targetShared?.content)
        val tutorialConflict = imported.inheritTutorial && (sourceShared == null || sourceShared.tutorialUrl != targetShared?.tutorialUrl)
        val disclaimerConflict = imported.inheritDisclaimer && (sourceShared == null || sourceShared.disclaimer != targetShared?.disclaimer)
        return imported.copy(
            content = if (contentConflict) effective.content else imported.content,
            tutorialUrl = if (tutorialConflict) effective.tutorialUrl else imported.tutorialUrl,
            disclaimer = if (disclaimerConflict) effective.disclaimer else imported.disclaimer,
            inheritContent = imported.inheritContent && !contentConflict,
            inheritTutorial = imported.inheritTutorial && !tutorialConflict,
            inheritDisclaimer = imported.inheritDisclaimer && !disclaimerConflict
        )
    }
}

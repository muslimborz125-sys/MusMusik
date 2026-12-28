package com.musmusik.app

import android.content.res.ColorStateList
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckedTextView
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat

/** Style the standard AppCompat chrome, leaving the caller's custom views alone. */
internal fun AlertDialog.Builder.showThemed(t: AppTheme = ThemeManager.current(context)): AlertDialog =
    show().also { it.applyStudioColors(t) }

internal fun AlertDialog.applyStudioColors(t: AppTheme) {
    val ink = ThemeUi.readable(t.textPrimary, t.surface)
    val action = ThemeUi.readable(t.accent, t.surface)
    window?.setBackgroundDrawable(ThemeUi.rounded(t.surface, ThemeUi.cornerRadius(t, 22f), ThemeUi.withAlpha(t.accent, 62), 1f))
    fun colorItem(view: View) {
        if (view is TextView && view !is EditText) {
            view.setTextColor(if (view is Button) action else ink)
            if (view is Button || view is CheckedTextView) {
                view.minimumHeight = ThemeUi.dp(view.context, 48)
                if (view is Button) view.isAllCaps = false
            }
            if (view is Button || view.id == androidx.appcompat.R.id.alertTitle) {
                view.typeface = ThemeUi.typeface(t, true, view.context)
            }
            if (view is CheckedTextView) {
                view.checkMarkTintList = ColorStateList.valueOf(action)
                view.setTextColor(ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked),intArrayOf()),intArrayOf(action,ink)))
            }
            if (view.id == androidx.appcompat.R.id.alertTitle) {
                view.textSize = 20f
                view.maxLines = 3
            }
        }
    }
    fun chrome(view: View) {
        if (view.id == androidx.appcompat.R.id.custom) return
        colorItem(view)
        if (view is ListView) {
            for (i in 0 until view.childCount) colorItem(view.getChildAt(i))
            view.setOnHierarchyChangeListener(object : ViewGroup.OnHierarchyChangeListener {
                override fun onChildViewAdded(parent: View?, child: View?) { child?.let { colorItem(it) } }
                override fun onChildViewRemoved(parent: View?, child: View?) = Unit
            })
        } else if (view is ViewGroup) {
            for (i in 0 until view.childCount) chrome(view.getChildAt(i))
        }
    }
    window?.decorView?.let { chrome(it) }
}

internal fun SwitchCompat.tintSwitch(t: AppTheme) {
    val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
    thumbTintList = ColorStateList(states, intArrayOf(ThemeUi.readable(t.accent, t.surface, 3.0), t.textSecondary))
    trackTintList = ColorStateList(states, intArrayOf(ThemeUi.withAlpha(t.accent, 125), ThemeUi.withAlpha(t.textSecondary, 68)))
}

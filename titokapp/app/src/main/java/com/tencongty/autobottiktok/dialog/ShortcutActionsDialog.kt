package com.tencongty.autobottiktok.dialog

import android.app.Dialog
import android.content.Context
import android.os.Bundle
import android.view.Window
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.tencongty.autobottiktok.R
import com.tencongty.autobottiktok.adapter.ShortcutActionsAdapter
import com.tencongty.autobottiktok.model.ShortcutAction
import com.tencongty.autobottiktok.workflows.Tiktok.VideoInteractionConfig
import android.widget.Button

/**
 * Dialog that displays and allows users to select actions to be performed in the shortcut
 */
class ShortcutActionsDialog(
    context: Context,
    private val actions: List<ShortcutAction>,
    private val onConfirm: (List<ShortcutAction>) -> Unit
) : Dialog(context) {

    private lateinit var adapter: ShortcutActionsAdapter
    private lateinit var recyclerView: RecyclerView
    private lateinit var cancelButton: Button
    private lateinit var startButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        setContentView(R.layout.shortcut_actions_dialog)

        // Initialize RecyclerView
        recyclerView = findViewById(R.id.shortcutActionsRecyclerView)
        recyclerView.layoutManager = LinearLayoutManager(context)
        
        // Initialize adapter
        adapter = ShortcutActionsAdapter(actions) { _, _ ->
            // No special handling needed when state changes
        }
        recyclerView.adapter = adapter

        // Setup buttons
        cancelButton = findViewById(R.id.shortcutCancelButton)
        startButton = findViewById(R.id.shortcutStartButton)

        // Setup events
        cancelButton.setOnClickListener { dismiss() }
        startButton.setOnClickListener {
            onConfirm(actions.filter { it.isEnabled })
            dismiss()
        }
    }

    companion object {
        /**
         * Create config from selected actions
         */
        fun createConfigFromActions(selectedActions: List<ShortcutAction>): VideoInteractionConfig {
            // By default, all actions will be disabled
            var likeEnabled = false
            var followEnabled = false
            var favoriteEnabled = false
            var repostEnabled = false
            var commentEnabled = false

            // Find and set each action
            selectedActions.forEach { action ->
                when (action.id) {
                    "like" -> likeEnabled = action.isEnabled
                    "follow" -> followEnabled = action.isEnabled
                    "favorite" -> favoriteEnabled = action.isEnabled
                    "repost" -> repostEnabled = action.isEnabled
                    "comment" -> commentEnabled = action.isEnabled
                }
            }

            // Create configuration based on selected actions
            return VideoInteractionConfig(
                minVideoIndex = 1,
                maxVideoIndex = 5,
                minWatchTime = 5,
                maxWatchTime = 10,
                likeEnabled = likeEnabled,
                likeProbability = 0.5f,
                likeDelayMin = 1,
                likeDelayMax = 3,
                favoriteEnabled = favoriteEnabled,
                favoriteProbability = 0.4f,
                favoriteDelayMin = 1,
                favoriteDelayMax = 2,
                commentEnabled = commentEnabled,
                commentProbability = 0.6f,
                commentDelayMin = 1,
                commentDelayMax = 2,
                commentContent = listOf("Great!", "Awesome!", "Nice video!"),
                commentTag = "user123",
                deleteCommentAfterDone = false
            )
        }
    }
} 
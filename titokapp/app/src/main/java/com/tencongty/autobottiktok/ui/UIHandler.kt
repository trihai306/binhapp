package com.tencongty.autobottiktok.ui

import android.app.Activity
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import com.tencongty.autobottiktok.R
import android.view.View

class UIHandler(private val activity: Activity) {
    
    // UI Components (nullable để tránh lỗi khi thiếu id trong layout)
    var btnStart: Button? = null
    var btnStop: Button? = null
    var btnLogin: Button? = null
    var btnAccessibility: Button? = null
    var btnVpn: Button? = null
    var btnProxy: Button? = null
    var btnTest: Button? = null
    var btnCloseTikTok: Button? = null
    var btnTestWebSocket: Button? = null
    var btnTestApi: Button? = null
    var btnTestNotification: Button? = null
    var btnTestRandomVideo: Button? = null
    var btnTestRandomLive: Button? = null
    var btnTestSpecificVideo: Button? = null
    var btnTestKeywordVideo: Button? = null
    var btnTestUserVideo: Button? = null
    var btnTestFollowUser: Button? = null
    var btnTestFollowKeyword: Button? = null
    var btnTestFollowBack: Button? = null
    var btnTestFollowSuggested: Button? = null
    var btnTestCreatePost: Button? = null
    var btnTestChangeName: Button? = null
    var btnTestChangeBio: Button? = null
    var btnTestUpdateAvatar: Button? = null
    var btnTestFriendInteraction: Button? = null
    var btnTestSpecificLive: Button? = null
    var btnTestTargetVideo: Button? = null
    var btnTestSwitchAccount: Button? = null
    var btnTestLogin: Button? = null
    // Removed: btnTestJoinGroup
    
    var etLogin: EditText? = null
    var etBioChange: EditText? = null
    var etFlowUser: EditText? = null
    var etVideoUrl: EditText? = null
    var etProxyHost: EditText? = null
    var etProxyPort: EditText? = null
    var etProxyUsername: EditText? = null
    var etProxyPassword: EditText? = null
    
    var tvStatus: TextView? = null
    var tvDeviceId: TextView? = null
    var tvIpAddress: TextView? = null
    var tvProxyStatus: TextView? = null
    var tvVpnStatus: TextView? = null
    var tvAccessibilityStatus: TextView? = null
    var tvWebSocketStatus: TextView? = null
    var tvApiStatus: TextView? = null
    var tvNotificationStatus: TextView? = null
    var tvRandomVideoStatus: TextView? = null
    var tvRandomLiveStatus: TextView? = null
    var tvSpecificVideoStatus: TextView? = null
    var tvKeywordVideoStatus: TextView? = null
    var tvUserVideoStatus: TextView? = null
    var tvFollowUserStatus: TextView? = null
    var tvFollowKeywordStatus: TextView? = null
    var tvFollowBackStatus: TextView? = null
    var tvFollowSuggestedStatus: TextView? = null
    var tvCreatePostStatus: TextView? = null
    var tvChangeNameStatus: TextView? = null
    var tvChangeBioStatus: TextView? = null
    var tvUpdateAvatarStatus: TextView? = null
    var tvFriendInteractionStatus: TextView? = null
    var tvSpecificLiveStatus: TextView? = null
    var tvTargetVideoStatus: TextView? = null
    var tvSwitchAccountStatus: TextView? = null
    var tvLoginStatus: TextView? = null

    private fun findId(name: String): Int {
        return activity.resources.getIdentifier(name, "id", activity.packageName)
    }

    private fun findButton(name: String): Button? {
        val id = findId(name)
        return if (id != 0) activity.findViewById(id) else null
    }

    private fun findEditText(name: String): EditText? {
        val id = findId(name)
        return if (id != 0) activity.findViewById(id) else null
    }

    private fun findTextView(name: String): TextView? {
        val id = findId(name)
        return if (id != 0) activity.findViewById(id) else null
    }
    
    fun initializeViews() {
        // Buttons
        btnStart = findButton("btnStart")
        btnStop = findButton("btnStop")
        btnLogin = findButton("btnLogin")
        btnAccessibility = findButton("accessibilityButton")
        btnVpn = findButton("btnVpn")
        btnProxy = findButton("btnProxy")
        btnTest = findButton("btnTest")
        btnCloseTikTok = findButton("btnCloseTikTok")
        btnTestWebSocket = findButton("btnTestWebSocket")
        btnTestApi = findButton("btnTestApi")
        btnTestNotification = findButton("btnTestNotification")
        btnTestRandomVideo = findButton("btnTestRandomVideo")
        btnTestRandomLive = findButton("btnTestRandomLive")
        btnTestSpecificVideo = findButton("btnTestSpecificVideo")
        btnTestKeywordVideo = findButton("btnTestKeywordVideo")
        btnTestUserVideo = findButton("btnTestUserVideo")
        btnTestFollowUser = findButton("btnTestFollowUser")
        btnTestFollowKeyword = findButton("btnTestFollowKeyword")
        btnTestFollowBack = findButton("btnTestFollowBack")
        btnTestFollowSuggested = findButton("btnTestFollowSuggested")
        btnTestCreatePost = findButton("btnTestCreatePost")
        btnTestChangeName = findButton("btnTestChangeName")
        btnTestChangeBio = findButton("btnTestChangeBio")
        btnTestUpdateAvatar = findButton("btnTestUpdateAvatar")
        btnTestFriendInteraction = findButton("btnTestFriendInteraction")
        btnTestSpecificLive = findButton("btnTestSpecificLive")
        btnTestTargetVideo = findButton("btnTestTargetVideo")
        btnTestSwitchAccount = findButton("btnTestSwitchAccount")
        btnTestLogin = findButton("btnTestLogin")
        // Removed: btnTestJoinGroup
        
        // EditTexts
        etLogin = findEditText("etLogin")
        etBioChange = findEditText("etBioChange")
        etFlowUser = findEditText("etFlowUser")
        etVideoUrl = findEditText("etVideoUrl")
        etProxyHost = findEditText("etProxyHost")
        etProxyPort = findEditText("etProxyPort")
        etProxyUsername = findEditText("etProxyUsername")
        etProxyPassword = findEditText("etProxyPassword")
        
        // TextViews
        tvStatus = findTextView("tvStatus")
        tvDeviceId = findTextView("tvDeviceId")
        tvIpAddress = findTextView("tvIpAddress")
        tvProxyStatus = findTextView("tvProxyStatus")
        tvVpnStatus = findTextView("tvVpnStatus")
        tvAccessibilityStatus = findTextView("tvAccessibilityStatus")
        tvWebSocketStatus = findTextView("tvWebSocketStatus")
        tvApiStatus = findTextView("tvApiStatus")
        tvNotificationStatus = findTextView("tvNotificationStatus")
        tvRandomVideoStatus = findTextView("tvRandomVideoStatus")
        tvRandomLiveStatus = findTextView("tvRandomLiveStatus")
        tvSpecificVideoStatus = findTextView("tvSpecificVideoStatus")
        tvKeywordVideoStatus = findTextView("tvKeywordVideoStatus")
        tvUserVideoStatus = findTextView("tvUserVideoStatus")
        tvFollowUserStatus = findTextView("tvFollowUserStatus")
        tvFollowKeywordStatus = findTextView("tvFollowKeywordStatus")
        tvFollowBackStatus = findTextView("tvFollowBackStatus")
        tvFollowSuggestedStatus = findTextView("tvFollowSuggestedStatus")
        tvCreatePostStatus = findTextView("tvCreatePostStatus")
        tvChangeNameStatus = findTextView("tvChangeNameStatus")
        tvChangeBioStatus = findTextView("tvChangeBioStatus")
        tvUpdateAvatarStatus = findTextView("tvUpdateAvatarStatus")
        tvFriendInteractionStatus = findTextView("tvFriendInteractionStatus")
        tvSpecificLiveStatus = findTextView("tvSpecificLiveStatus")
        tvTargetVideoStatus = findTextView("tvTargetVideoStatus")
        tvSwitchAccountStatus = findTextView("tvSwitchAccountStatus")
        tvLoginStatus = findTextView("tvLoginStatus")
    }
}

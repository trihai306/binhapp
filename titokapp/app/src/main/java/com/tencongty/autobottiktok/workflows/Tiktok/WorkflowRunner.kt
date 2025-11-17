package com.tencongty.autobottiktok.workflows.Tiktok

import android.content.Context
import android.widget.Toast
import com.tencongty.autobottiktok.AutoBotTikTokApp.Companion.logger
import com.tencongty.autobottiktok.manager.ServiceManager
import com.tencongty.autobottiktok.service.TikTokBaseService
import com.tencongty.autobottiktok.service.WorkflowOverlayService
import com.tencongty.autobottiktok.websocket.WebSocketManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.random.Random

class WorkflowRunner(private val context: Context) {

    private suspend fun showToast(message: String) {
        withContext(Dispatchers.Main) {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
    
    /**
     * Execute workflow with retry logic:
     * - Retry 2-3 times if workflow fails
     * - Restart TikTok app between retries
     * - Show error message if all retries fail
     */
    private suspend fun executeWorkflowWithRetry(
        workflowName: String,
        maxRetries: Int = 2,
        workflowExecution: suspend () -> Unit
    ) {
        var attempt = 1
        val totalAttempts = maxRetries + 1
        var lastException: Exception? = null
        
        repeat(totalAttempts) {
            try {
                logger?.log("[$workflowName] Bắt đầu thực hiện (lần $attempt/$totalAttempts)")
                WebSocketManager.sendLog("[$workflowName] Bắt đầu thực hiện (lần $attempt/$totalAttempts)")
                
                // Execute workflow
                workflowExecution()
                
                // If we reach here, workflow completed successfully
                logger?.log("[$workflowName] Workflow hoàn thành thành công ở lần thử $attempt")
                WebSocketManager.sendLog("[$workflowName] Workflow hoàn thành thành công ở lần thử $attempt")
                return
                
            } catch (e: Exception) {
                lastException = e
                logger?.log("[$workflowName] Lỗi ở lần thử $attempt: ${e.message}")
                WebSocketManager.sendLog("[$workflowName] Lỗi ở lần thử $attempt: ${e.message}")
                
                // If this is not the last attempt, restart app and retry
                if (attempt < totalAttempts) {
                    logger?.log("[$workflowName] Thử lại lần ${attempt + 1} sau khi khởi động lại TikTok")
                    WebSocketManager.sendLog("[$workflowName] Thử lại lần ${attempt + 1} sau khi khởi động lại TikTok")
                    
                    // Restart TikTok app
                    try {
                        val service = ServiceManager.getAccessibilityService()
                        if (service != null) {
                            val tikTokService = TikTokBaseService(service)
                            tikTokService.logInfo(
                                "Đang đóng và mở lại TikTok để thử lại workflow",
                                "Khởi động lại ứng dụng",
                                "Retry $attempt"
                            )
                            
                            // Close and restart TikTok
                            if (tikTokService.startTikTokApp(forceRestart = true)) {
                                delay(3000L) // Wait for app to restart
                                logger?.log("[$workflowName] Đã khởi động lại TikTok, tiếp tục thử lại")
                            } else {
                                logger?.log("[$workflowName] Không thể khởi động lại TikTok")
                                WebSocketManager.sendLog("[$workflowName] Không thể khởi động lại TikTok")
                            }
                        }
                    } catch (restartException: Exception) {
                        logger?.log("[$workflowName] Lỗi khi khởi động lại TikTok: ${restartException.message}")
                        WebSocketManager.sendLog("[$workflowName] Lỗi khi khởi động lại TikTok: ${restartException.message}")
                    }
                    
                    // Delay before retry
                    delay(Random.nextLong(2000, 3000))
                }
            }
            
            attempt++
        }
        
        // All retries failed
        val errorMessage = "Workflow thất bại sau $totalAttempts lần thử. Vui lòng thử lại."
        logger?.log("[$workflowName] $errorMessage")
        WebSocketManager.sendLog("[$workflowName] $errorMessage")
        showToast(errorMessage)
        
        if (lastException != null) {
            logger?.log("[$workflowName] Exception cuối cùng: ${lastException.message}")
            WebSocketManager.sendLog("[$workflowName] Exception cuối cùng: ${lastException.message}")
        }
    }

    suspend fun runChangeNameWorkFlow(config: ChangeNameConfig) = withContext(Dispatchers.Default) {
        try {
            val service = ServiceManager.getAccessibilityService()
            if (service == null) {
                showToast("Không thể truy cập Accessibility Service khi chạy workflow (service is null).")
                logger?.log("ChangeNameManager: Aborted, ServiceManager.getAccessibilityService() is null.")
                WebSocketManager.sendLog("ChangeNameManager: Aborted, ServiceManager.getAccessibilityService() is null.")
                return@withContext
            }
            WorkflowOverlayService.startWorkflowOverlayService(context)
            showToast("Bắt đầu tự động hóa...")
            logger?.log("ChangeNameManager: Starting ChangeNameManager.")
            WebSocketManager.sendLog("ChangeNameManager: Starting ChangeNameManager.")
            val workflow = ChangeNameManager(service, config)
            workflow.run()
            showToast("Workflow hoàn thành.")
            logger?.log("ChangeNameManager: Workflow execution completed.")
            WebSocketManager.sendLog("ChangeNameManager: Workflow execution completed.")
        } catch (e: Exception) {
            showToast("Lỗi workflow: ${e.localizedMessage}")
            logger?.log("ChangeNameManager: Workflow execution failed: ${e.message}")
            WebSocketManager.sendLog("ChangeNameManager: Workflow execution failed: ${e.message}")
        }
    }

    suspend fun runChangeAvatarWorkFlow(config: ChangeAvatarConfig) = withContext(Dispatchers.Default) {
        try {
            val service = ServiceManager.getAccessibilityService()
            if (service == null) {
                showToast("Không thể truy cập Accessibility Service khi chạy workflow (service is null).")
                logger?.log("ChangeAvatarManager: Aborted, ServiceManager.getAccessibilityService() is null.")
                WebSocketManager.sendLog("ChangeAvatarManager: Aborted, ServiceManager.getAccessibilityService() is null.")
                return@withContext
            }
            WorkflowOverlayService.startWorkflowOverlayService(context)
            showToast("Bắt đầu tự động hóa...")
            logger?.log("ChangeAvatarManager: Starting ChangeAvatarManager.")
            WebSocketManager.sendLog("ChangeAvatarManager: Starting ChangeAvatarManager.")
            val workflow = ChangeAvatarManager(service, config)
            workflow.run()
            showToast("Workflow hoàn thành.")
            logger?.log("ChangeAvatarManager: Workflow execution completed.")
            WebSocketManager.sendLog("ChangeAvatarManager: Workflow execution completed.")
        } catch (e: Exception) {
            showToast("Lỗi workflow: ${e.localizedMessage}")
            logger?.log("ChangeAvatarManager: Workflow execution failed: ${e.message}")
            WebSocketManager.sendLog("ChangeAvatarManager: Workflow execution failed: ${e.message}")
        }
    }

    suspend fun runChangeBioWorkFlow(config: ChangeBioConfig) = withContext(Dispatchers.Default) {
        try {
            val service = ServiceManager.getAccessibilityService()
            if (service == null) {
                showToast("Không thể truy cập Accessibility Service khi chạy workflow (service is null).")
                logger?.log("ChangeBioManager: Aborted, ServiceManager.getAccessibilityService() is null.")
                WebSocketManager.sendLog("ChangeBioManager: Aborted, ServiceManager.getAccessibilityService() is null.")
                return@withContext
            }
            WorkflowOverlayService.startWorkflowOverlayService(context)
            showToast("Bắt đầu tự động hóa...")
            logger?.log("ChangeBioManager: Starting ChangeBioManager.")
            WebSocketManager.sendLog("ChangeBioManager: Starting ChangeBioManager.")
            val workflow = ChangeBioManager(service, config)
            workflow.run()
            showToast("Workflow hoàn thành.")
            logger?.log("ChangeBioManager: Workflow execution completed.")
            WebSocketManager.sendLog("ChangeBioManager: Workflow execution completed.")
        } catch (e: Exception) {
            showToast("Lỗi workflow: ${e.localizedMessage}")
            logger?.log("ChangeBioManager: Workflow execution failed: ${e.message}")
            WebSocketManager.sendLog("ChangeBioManager: Workflow execution failed: ${e.message}")
        }
    }

    suspend fun runPostVideoWorkFlow(config: PostVideoConfig) = withContext(Dispatchers.Default) {
        try {
            val service = ServiceManager.getAccessibilityService()
            if (service == null) {
                showToast("Không thể truy cập Accessibility Service khi chạy workflow (service is null).")
                logger?.log("runPostVideoWorkFlow: Aborted, ServiceManager.getAccessibilityService() is null.")
                WebSocketManager.sendLog("runPostVideoWorkFlow: Aborted, ServiceManager.getAccessibilityService() is null.")
                return@withContext
            }
            WorkflowOverlayService.startWorkflowOverlayService(context)
            showToast("Bắt đầu tự động hóa...")
            logger?.log("runPostVideoWorkFlow: Starting PostVideoWorkFlow.")
            WebSocketManager.sendLog("runPostVideoWorkFlow: Starting PostVideoWorkFlow.")
            val workflow = PostVideoManager(service, config)
            workflow.run()
            showToast("Workflow hoàn thành.")
            logger?.log("runPostVideoWorkFlow: Workflow execution completed.")
            WebSocketManager.sendLog("runPostVideoWorkFlow: Workflow execution completed.")
        } catch (e: Exception) {
            showToast("Lỗi workflow: ${e.localizedMessage}")
            logger?.log("runPostVideoWorkFlow: Workflow execution failed: ${e.message}")
            WebSocketManager.sendLog("runPostVideoWorkFlow: Workflow execution failed: ${e.message}")
        }
    }

    suspend fun runFollowBackWorkFlow(config: FollowBackConfig) = withContext(Dispatchers.Default) {
        try {
            val service = ServiceManager.getAccessibilityService()
            if (service == null) {
                showToast("Không thể truy cập Accessibility Service khi chạy workflow (service is null).")
                logger?.log("runFollowBackWorkFlow: Aborted, ServiceManager.getAccessibilityService() is null.")
                WebSocketManager.sendLog("runFollowBackWorkFlow: Aborted, ServiceManager.getAccessibilityService() is null.")
                return@withContext
            }
            WorkflowOverlayService.startWorkflowOverlayService(context)
            showToast("Bắt đầu tự động hóa...")
            logger?.log("runFollowBackWorkFlow: Starting runFollowBackWorkFlow.")
            WebSocketManager.sendLog("runFollowBackWorkFlow: Starting runFollowBackWorkFlow.")
            val workflow = FollowBackManager(service, config)
            workflow.run()
            showToast("Workflow hoàn thành.")
            logger?.log("runFollowBackWorkFlow: Workflow execution completed.")
            WebSocketManager.sendLog("runFollowBackWorkFlow: Workflow execution completed.")
        } catch (e: Exception) {
            showToast("Lỗi workflow: ${e.localizedMessage}")
            logger?.log("runFollowBackWorkFlow: Workflow execution failed: ${e.message}")
            WebSocketManager.sendLog("runFollowBackWorkFlow: Workflow execution failed: ${e.message}")
        }
    }

    suspend fun runFollowSuggestedUsersWorkflow(config: FollowSuggestedUsersConfig) = withContext(Dispatchers.Default) {
        try {
            val service = ServiceManager.getAccessibilityService()
            if (service == null) {
                showToast("Không thể truy cập Accessibility Service khi chạy workflow (service is null).")
                logger?.log("runFollowSuggestedUsersWorkflow: Aborted, ServiceManager.getAccessibilityService() is null.")
                WebSocketManager.sendLog("runFollowSuggestedUsersWorkflow: Aborted, ServiceManager.getAccessibilityService() is null.")
                return@withContext
            }
            WorkflowOverlayService.startWorkflowOverlayService(context)
            showToast("Bắt đầu tự động hóa...")
            logger?.log("runFollowSuggestedUsersWorkflow: Starting runFollowSuggestedUsersWorkflow.")
            WebSocketManager.sendLog("runFollowSuggestedUsersWorkflow: Starting runFollowSuggestedUsersWorkflow.")
            val workflow = FollowSuggestedUsersManager(service, config)
            workflow.run()
            showToast("Workflow hoàn thành.")
            logger?.log("runFollowSuggestedUsersWorkflow: Workflow execution completed.")
            WebSocketManager.sendLog("runFollowSuggestedUsersWorkflow: Workflow execution completed.")
        } catch (e: Exception) {
            showToast("Lỗi workflow: ${e.localizedMessage}")
            logger?.log("runFollowSuggestedUsersWorkflow: Workflow execution failed: ${e.message}")
            WebSocketManager.sendLog("runFollowSuggestedUsersWorkflow: Workflow execution failed: ${e.message}")
        }
    }

    suspend fun runFollowUserByKeywordWorkFlow(config: FollowUserByKeywordConfig) = withContext(Dispatchers.Default) {
        try {
            val service = ServiceManager.getAccessibilityService()
            if (service == null) {
                showToast("Không thể truy cập Accessibility Service khi chạy workflow (service is null).")
                logger?.log("runFollowUserByKeywordWorkFlow: Aborted, ServiceManager.getAccessibilityService() is null.")
                WebSocketManager.sendLog("runFollowUserByKeywordWorkFlow: Aborted, ServiceManager.getAccessibilityService() is null.")
                return@withContext
            }
            WorkflowOverlayService.startWorkflowOverlayService(context)
            showToast("Bắt đầu tự động hóa...")
            logger?.log("runFollowUserByKeywordWorkFlow: Starting runFollowUserByKeywordWorkFlow.")
            WebSocketManager.sendLog("runFollowUserByKeywordWorkFlow: Starting RandomVideoInteractionWorkflow.")
            val workflow = FollowUserByKeywordManager(service, config)
            workflow.run()
            showToast("Workflow hoàn thành.")
            logger?.log("runFollowUserByKeywordWorkFlow: Workflow execution completed.")
            WebSocketManager.sendLog("runFollowUserByKeywordWorkFlow: Workflow execution completed.")
        } catch (e: Exception) {
            showToast("Lỗi workflow: ${e.localizedMessage}")
            logger?.log("runFollowUserByKeywordWorkFlow: Workflow execution failed: ${e.message}")
            WebSocketManager.sendLog("runFollowUserByKeywordWorkFlow: Workflow execution failed: ${e.message}")
        }
    }

    suspend fun runVideoKeywordInteraction(config: VideoKeywordInteractionConfig) = withContext(Dispatchers.Default) {
        val service = ServiceManager.getAccessibilityService()
        if (service == null) {
            showToast("Không thể truy cập Accessibility Service khi chạy workflow (service is null).")
            logger?.log("runVideoKeywordInteraction: Aborted, ServiceManager.getAccessibilityService() is null.")
            WebSocketManager.sendLog("runVideoKeywordInteraction: Aborted, ServiceManager.getAccessibilityService() is null.")
            return@withContext
        }
        
        try {
            WorkflowOverlayService.startWorkflowOverlayService(context)
            showToast("Bắt đầu tự động hóa...")
            
            executeWorkflowWithRetry(
                workflowName = "runVideoKeywordInteraction",
                maxRetries = 2,
                workflowExecution = {
                val workflowConfig = config
                logger?.log("runVideoKeywordInteraction: Starting VideoKeywordInteractionManager.")
                WebSocketManager.sendLog("runVideoKeywordInteraction: Starting VideoKeywordInteractionManager.")
                val workflow = VideoKeywordInteractionManager(service, workflowConfig)
                workflow.run()
                withContext(Dispatchers.Main) {
                    showToast("Workflow hoàn thành.")
                }
                logger?.log("runVideoKeywordInteraction: Workflow execution completed.")
                WebSocketManager.sendLog("runVideoKeywordInteraction: Workflow execution completed.")
                }
            )
        } catch (e: Exception) {
            showToast("Lỗi workflow: ${e.localizedMessage}")
            logger?.log("runVideoKeywordInteraction: Workflow execution failed: ${e.message}")
            WebSocketManager.sendLog("runVideoKeywordInteraction: Workflow execution failed: ${e.message}")
        } finally {
            // Đảm bảo ẩn overlay khi hoàn thành hoặc có lỗi
            WorkflowOverlayService.hideOverlay(context)
        }
    }

    suspend fun runVideoUserKeywordInteraction(config: VideoUserInteractionConfig) = withContext(Dispatchers.Default) {
        try {
            val service = ServiceManager.getAccessibilityService()
            if (service == null) {
                showToast("Không thể truy cập Accessibility Service khi chạy workflow (service is null).")
                logger?.log("runVideoUserKeywordInteraction: Aborted, ServiceManager.getAccessibilityService() is null.")
                WebSocketManager.sendLog("runVideoUserKeywordInteraction: Aborted, ServiceManager.getAccessibilityService() is null.")
                return@withContext
            }
            val workflowConfig = config
            WorkflowOverlayService.startWorkflowOverlayService(context)
            showToast("Bắt đầu tự động hóa...")
            logger?.log("runVideoUserKeywordInteraction: Starting VideoUserInteractionManager.")
            WebSocketManager.sendLog("runVideoUserKeywordInteraction: Starting VideoUserInteractionManager.")
            val workflow = VideoUserInteractionManager(service, workflowConfig)
            workflow.run()
            showToast("Workflow hoàn thành.")
            logger?.log("runVideoUserKeywordInteraction: Workflow execution completed.")
            WebSocketManager.sendLog("runVideoUserKeywordInteraction: Workflow execution completed.")
        } catch (e: Exception) {
            showToast("Lỗi workflow: ${e.localizedMessage}")
            logger?.log("runVideoUserKeywordInteraction: Workflow execution failed: ${e.message}")
            WebSocketManager.sendLog("runVideoUserKeywordInteraction: Workflow execution failed: ${e.message}")
        }
    }

    suspend fun runFollowUser(config: FollowUserConfig) = withContext(Dispatchers.Default) {
        try {
            val service = ServiceManager.getAccessibilityService()
            if (service == null) {
                showToast("Không thể truy cập Accessibility Service khi chạy workflow (service is null).")
                logger?.log("runFollowUser: Aborted, ServiceManager.getAccessibilityService() is null.")
                WebSocketManager.sendLog("runFollowUser: Aborted, ServiceManager.getAccessibilityService() is null.")
                return@withContext
            }
            val workflowConfig = config
            WorkflowOverlayService.startWorkflowOverlayService(context)
            showToast("Bắt đầu tự động hóa...")
            logger?.log("runFollowUser: Starting runFollowUser.")
            WebSocketManager.sendLog("runFollowUser: Starting RandomVideoInteractionWorkflow.")
            val workflow = FollowUserManager(service, workflowConfig)
            workflow.run()
            showToast("Workflow hoàn thành.")
            logger?.log("runFollowUser: Workflow execution completed.")
            WebSocketManager.sendLog("runFollowUser: Workflow execution completed.")
        } catch (e: Exception) {
            showToast("Lỗi workflow: ${e.localizedMessage}")
            logger?.log("runFollowUser: Workflow execution failed: ${e.message}")
            WebSocketManager.sendLog("runFollowUser: Workflow execution failed: ${e.message}")
        }
    }

    suspend fun runVideoTargetInteractionWorkflow(config: VideoTargetInteractionConfig) = withContext(Dispatchers.Default) {
        try {
            val service = ServiceManager.getAccessibilityService()
            if (service == null) {
                showToast("Không thể truy cập Accessibility Service khi chạy workflow (service is null).")
                logger?.log("runVideoTargetInteractionWorkflow: Aborted, ServiceManager.getAccessibilityService() is null.")
                WebSocketManager.sendLog("runVideoTargetInteractionWorkflow: Aborted, ServiceManager.getAccessibilityService() is null.")
                return@withContext
            }
            val workflowConfig = config
            showToast("Bắt đầu tự động hóa...")
            logger?.log("runVideoTargetInteractionWorkflow: Starting runVideoTargetInteractionWorkflow.")
            WebSocketManager.sendLog("runVideoTargetInteractionWorkflow: Starting runVideoTargetInteractionWorkflow.")
            val workflow = VideoTargetInteractionWorkflow(service, workflowConfig)
            workflow.run()
            showToast("Workflow hoàn thành.")
            logger?.log("runVideoTargetInteractionWorkflow: Workflow execution completed.")
            WebSocketManager.sendLog("runVideoTargetInteractionWorkflow: Workflow execution completed.")
        } catch (e: Exception) {
            showToast("Lỗi workflow: ${e.localizedMessage}")
            logger?.log("runVideoTargetInteractionWorkflow: Workflow execution failed: ${e.message}")
            WebSocketManager.sendLog("runVideoTargetInteractionWorkflow: Workflow execution failed: ${e.message}")
        }
    }

    suspend fun runWorkflowSetupRandomLive(config: RandomLiveInteractionConfig) = withContext(Dispatchers.Default) {
        val service = ServiceManager.getAccessibilityService()
        if (service == null) {
            showToast("Không thể truy cập Accessibility Service khi chạy workflow (service is null).")
            logger?.log("runWorkflowSafely: Aborted, ServiceManager.getAccessibilityService() is null.")
            WebSocketManager.sendLog("runWorkflowSafely: Aborted, ServiceManager.getAccessibilityService() is null.")
            return@withContext
        }
        
        try {
            WorkflowOverlayService.startWorkflowOverlayService(context)
            showToast("Bắt đầu tự động hóa...")
            
            executeWorkflowWithRetry(
                workflowName = "runWorkflowSetupRandomLive",
                maxRetries = 2,
                workflowExecution = {
                val workflowConfig = config
                logger?.log("runWorkflowSafely: Starting RandomLiveInteractionWorkflow.")
                WebSocketManager.sendLog("runWorkflowSafely: Starting RandomLiveInteractionWorkflow.")
                val workflow = RandomLiveInteractionWorkflow(service, workflowConfig)
                workflow.run()
                withContext(Dispatchers.Main) {
                    showToast("Workflow hoàn thành.")
                }
                logger?.log("runWorkflowSafely: Workflow execution completed.")
                WebSocketManager.sendLog("runWorkflowSafely: Workflow execution completed.")
                }
            )
        } catch (e: Exception) {
            showToast("Lỗi workflow: ${e.localizedMessage}")
            logger?.log("runWorkflowSafely: Workflow execution failed: ${e.message}")
            WebSocketManager.sendLog("runWorkflowSafely: Workflow execution failed: ${e.message}")
        } finally {
            // Đảm bảo ẩn overlay khi hoàn thành hoặc có lỗi
            WorkflowOverlayService.hideOverlay(context)
        }
    }

    suspend fun runRandomVideoInteractionWorkflow(config: VideoInteractionConfig) = withContext(Dispatchers.Default) {
        val service = ServiceManager.getAccessibilityService()
        if (service == null) {
            showToast("Không thể truy cập Accessibility Service khi chạy workflow (service is null).")
            logger?.log("runRandomVideoInteractionWorkflow: Aborted, ServiceManager.getAccessibilityService() is null.")
            WebSocketManager.sendLog("runRandomVideoInteractionWorkflow: Aborted, ServiceManager.getAccessibilityService() is null.")
            return@withContext
        }
        
        try {
            WorkflowOverlayService.startWorkflowOverlayService(context)
            showToast("Bắt đầu tự động hóa...")
            
            executeWorkflowWithRetry(
                workflowName = "runRandomVideoInteractionWorkflow",
                maxRetries = 2,
                workflowExecution = {
                val workflowConfig = config
                logger?.log("runRandomVideoInteractionWorkflow: Starting RandomVideoInteractionWorkflow.")
                WebSocketManager.sendLog("runRandomVideoInteractionWorkflow: Starting RandomVideoInteractionWorkflow.")
                val workflow = RandomVideoInteractionWorkflow(service, workflowConfig)
                workflow.run()
                withContext(Dispatchers.Main) {
                    showToast("Workflow hoàn thành.")
                }
                logger?.log("runRandomVideoInteractionWorkflow: Workflow execution completed.")
                WebSocketManager.sendLog("runRandomVideoInteractionWorkflow: Workflow execution completed.")
                }
            )
        } catch (e: Exception) {
            showToast("Lỗi workflow: ${e.localizedMessage}")
            logger?.log("runRandomVideoInteractionWorkflow: Workflow execution failed: ${e.message}")
            WebSocketManager.sendLog("runRandomVideoInteractionWorkflow: Workflow execution failed: ${e.message}")
        } finally {
            // Đảm bảo ẩn overlay khi hoàn thành hoặc có lỗi
            WorkflowOverlayService.hideOverlay(context)
        }
    }

    suspend fun runFriendInteractionWorkflow(config: VideoFriendInteractionConfig) = withContext(Dispatchers.Default) {
        try {
            val service = ServiceManager.getAccessibilityService()
            if (service == null) {
                showToast("Không thể truy cập Accessibility Service khi chạy workflow (service is null).")
                logger?.log("runFriendInteractionWorkflow: Aborted, ServiceManager.getAccessibilityService() is null.")
                WebSocketManager.sendLog("runFriendInteractionWorkflow: Aborted, ServiceManager.getAccessibilityService() is null.")
                return@withContext
            }
            val workflowConfig = config
            WorkflowOverlayService.startWorkflowOverlayService(context)
            showToast("Bắt đầu tự động hóa...")
            logger?.log("runFriendInteractionWorkflow: Starting runFriendInteractionWorkflow.")
            WebSocketManager.sendLog("runWorkflowSafely: Starting runFriendInteractionWorkflow.")
            val workflow = FriendInteractionWorkflow(service, workflowConfig)
            workflow.run()
            showToast("Workflow hoàn thành.")
            logger?.log("runFriendInteractionWorkflow: Workflow execution completed.")
            WebSocketManager.sendLog("runFriendInteractionWorkflow: Workflow execution completed.")
        } catch (e: Exception) {
            showToast("Lỗi workflow: ${e.localizedMessage}")
            logger?.log("runFriendInteractionWorkflow: Workflow execution failed: ${e.message}")
            WebSocketManager.sendLog("runFriendInteractionWorkflow: Workflow execution failed: ${e.message}")
        }
    }

    suspend fun runWorkflowSwitchAccount(config: SwitchAccountConfig) = withContext(Dispatchers.Default) {
        try {
            val service = ServiceManager.getAccessibilityService()
            if (service == null) {
                showToast("Không thể truy cập Accessibility Service khi chạy workflow (service is null).")
                logger?.log("runWorkflowSwitchAccount: Aborted, ServiceManager.getAccessibilityService() is null.")
                WebSocketManager.sendLog("runWorkflowSwitchAccount: Aborted, ServiceManager.getAccessibilityService() is null.")
                return@withContext
            }
            val workflowConfig = config
            showToast("Bắt đầu tự động hóa...")
            logger?.log("runWorkflowSwitchAccount: Starting NotificationWorkflow.")
            WebSocketManager.sendLog("runWorkflowSwitchAccount: Starting NotificationWorkflow.")
            val workflow = SwitchAccountManager(service, workflowConfig)
            workflow.run()
            showToast("Workflow hoàn thành.")
            logger?.log("runWorkflowSwitchAccount: Workflow execution completed.")
            WebSocketManager.sendLog("runWorkflowSwitchAccount: Workflow execution completed.")
        } catch (e: Exception) {
            showToast("Lỗi workflow: ${e.localizedMessage}")
            logger?.log("runWorkflowSwitchAccount: Workflow execution failed: ${e.message}")
            WebSocketManager.sendLog("runWorkflowSwitchAccount: Workflow execution failed: ${e.message}")
        }
    }

    suspend fun runNotificationWorkflow(config: NotificationConfig, videoInteractionConfig: VideoInteractionConfig) = withContext(Dispatchers.Default) {
        try {
            val service = ServiceManager.getAccessibilityService()
            if (service == null) {
                showToast("Không thể truy cập Accessibility Service khi chạy workflow (service is null).")
                logger?.log("runWorkflowSafely: Aborted, ServiceManager.getAccessibilityService() is null.")
                WebSocketManager.sendLog("runWorkflowSafely: Aborted, ServiceManager.getAccessibilityService() is null.")
                return@withContext
            }
            WorkflowOverlayService.startWorkflowOverlayService(context)
            showToast("Bắt đầu tự động hóa...")
            logger?.log("runWorkflowSafely: Starting NotificationWorkflow.")
            WebSocketManager.sendLog("runWorkflowSafely: Starting NotificationWorkflow.")
            val workflow = NotificationWorkflow(config, service, videoInteractionConfig)
            workflow.run()
            showToast("Workflow hoàn thành.")
            logger?.log("runWorkflowSafely: Workflow execution completed.")
            WebSocketManager.sendLog("runWorkflowSafely: Workflow execution completed.")
        } catch (e: Exception) {
            showToast("Lỗi workflow: ${e.localizedMessage}")
            logger?.log("runWorkflowSafely: Workflow execution failed: ${e.message}")
            WebSocketManager.sendLog("runWorkflowSafely: Workflow execution failed: ${e.message}")
        }
    }

    suspend fun runWorkflowLogin(config: LoginConfig) = withContext(Dispatchers.Default) {
        try {
            val service = ServiceManager.getAccessibilityService()
            if (service == null) {
                showToast("Không thể truy cập Accessibility Service khi chạy workflow (service is null).")
                logger?.log("runWorkflowLogin: Aborted, ServiceManager.getAccessibilityService() is null.")
                WebSocketManager.sendLog("runWorkflowLogin: Aborted, ServiceManager.getAccessibilityService() is null.")
                return@withContext
            }
            val workflowConfig = config
            WorkflowOverlayService.startWorkflowOverlayService(context)
            showToast("Bắt đầu tự động hóa...")
            logger?.log("runWorkflowLogin: Starting LoginWorkflow.")
            WebSocketManager.sendLog("runWorkflowLogin: Starting LoginWorkflow.")
            val workflow = LoginWorkflow(service, workflowConfig)
            workflow.run()
            showToast("Workflow hoàn thành.")
            logger?.log("runWorkflowLogin: Workflow execution completed.")
            WebSocketManager.sendLog("runWorkflowLogin: Workflow execution completed.")
        } catch (e: Exception) {
            showToast("Lỗi workflow: ${e.localizedMessage}")
            logger?.log("runWorkflowLogin: Workflow execution failed: ${e.message}")
            WebSocketManager.sendLog("runWorkflowLogin: Workflow execution failed: ${e.message}")
        }
    }
}



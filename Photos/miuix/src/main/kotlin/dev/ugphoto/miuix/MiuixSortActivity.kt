package dev.ugphoto.miuix

import android.os.Bundle
import android.view.Window
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ugphoto.bridge.FolderSortPolicy
import dev.ugphoto.bridge.FolderSorting
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.RadioButtonLocation
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

class MiuixSortActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val policy = FolderSorting.policy(this)
        setContent {
            MiuixTheme(colors = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                SortSettings(policy)
            }
        }
    }

    private fun saved(success: Boolean): Boolean {
        if (!success) Toast.makeText(this, "排序设置保存失败，请重试", Toast.LENGTH_SHORT).show()
        return success
    }

    @Composable
    private fun SortSettings(policy: FolderSortPolicy) {
        var global by remember { mutableStateOf(policy.global()) }
        var inherit by remember { mutableStateOf(policy.inherit()) }
        var defaultSort by remember { mutableStateOf(policy.defaultSort()) }
        var choosing by rememberSaveable { mutableStateOf(false) }
        BackHandler(enabled = choosing) { choosing = false }
        AnimatedContent(
            targetState = choosing,
            transitionSpec = {
                val direction = if (targetState) 1 else -1
                (slideInHorizontally(tween(260)) { direction * it / 4 } + fadeIn(tween(200))) togetherWith
                    (slideOutHorizontally(tween(240)) { -direction * it / 5 } + fadeOut(tween(150)))
            },
            label = "Folder sort"
        ) { picker ->
            val behavior = MiuixScrollBehavior()
            Scaffold(topBar = {
                TopAppBar(
                    title = if (picker) "默认排序" else "排序设置",
                    scrollBehavior = behavior,
                    navigationIcon = {
                        IconButton(onClick = { if (picker) choosing = false else finish() }) {
                            Icon(MiuixIcons.Back, "返回", Modifier.size(26.dp))
                        }
                    }
                )
            }) { insets ->
                Box(Modifier.fillMaxSize().padding(insets), contentAlignment = Alignment.TopCenter) {
                    Column(
                        Modifier.widthIn(max = 640.dp).fillMaxSize()
                            .nestedScroll(behavior.nestedScrollConnection)
                            .verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)
                            .padding(bottom = 24.dp)
                    ) {
                        if (picker) {
                            SmallTitle("新文件夹的排序方式")
                            Card {
                                FolderSortPolicy.VALUES.forEachIndexed { i, value ->
                                    RadioButtonPreference(
                                        title = FolderSortPolicy.LABELS[i],
                                        selected = value == defaultSort,
                                        radioButtonLocation = RadioButtonLocation.End,
                                        onClick = {
                                            if (saved(policy.setDefault(value))) {
                                                defaultSort = value
                                                choosing = false
                                            }
                                        }
                                    )
                                }
                            }
                        } else {
                            SmallTitle("文件夹排序")
                            Card {
                                SwitchPreference(
                                    title = "全局一致", summary = "所有文件夹使用同一套排序规则",
                                    checked = global,
                                    onCheckedChange = { if (saved(policy.setGlobal(it))) global = it }
                                )
                            }
                            AnimatedVisibility(visible = !global) {
                                Column {
                                    Spacer(Modifier.height(12.dp))
                                    SmallTitle("独立排序")
                                    Card {
                                        ArrowPreference(
                                            title = "默认排序", summary = FolderSortPolicy.label(defaultSort),
                                            onClick = { choosing = true }
                                        )
                                        SwitchPreference(
                                            title = "继承父目录排序", summary = "首次打开时沿用父目录的排序规则",
                                            checked = inherit,
                                            onCheckedChange = { if (saved(policy.setInherit(it))) inherit = it }
                                        )
                                    }
                                    Text(
                                        "已设置过排序的文件夹会保留各自的选择。",
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                        fontSize = 13.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

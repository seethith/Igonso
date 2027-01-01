package com.igonso.app.ui.components

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.igonso.app.ui.theme.OledColors
import com.igonso.app.ui.viewmodel.IgonsoController

/** Shared official E-Hentai Cloud My Tags Management Sheet (accessible from Home's `关注` feed). */
@Composable
fun CloudMyTagsSheet(
    controller: IgonsoController,
    onDismiss: () -> Unit,
) {
    val myTagsState by controller.myTags.collectAsState()
    val context = LocalContext.current
    var newTagInput by remember { mutableStateOf("") }
    val translator = controller.engine.tagTranslator

    HitonseeBottomSheet(
        onDismissRequest = onDismiss,
        scrollable = true,
        maxHeightFraction = 0.85f,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "云端关注标签 (My Tags)",
                        color = OledColors.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.5.sp,
                    )
                    Text(
                        text = "同步至 E-Hentai 官网，控制「关注」动态流与云端隐藏",
                        color = OledColors.TextSecondary,
                        fontSize = 11.5.sp,
                    )
                }
                TextButton(
                    onClick = { controller.loadMyTags(forceRefresh = true) },
                    enabled = !myTagsState.isLoading,
                ) {
                    Text("刷新", fontSize = 12.5.sp)
                }
            }

            HitonseeSectionCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                OutlinedTextField(
                    value = newTagInput,
                    onValueChange = { newTagInput = it },
                    placeholder = { Text("例如 artist:xxx 或 parody:nikke", fontSize = 12.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = igonsoTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            val t = newTagInput.trim()
                            if (t.isNotEmpty()) {
                                controller.addCloudMyTag(t, watched = true, hidden = false) { ok, msg ->
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    if (ok) newTagInput = ""
                                }
                            }
                        },
                        enabled = !myTagsState.isSubmitting && newTagInput.isNotBlank(),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(40.dp),
                    ) { Text("加入关注 (Watch)", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold) }
                    OutlinedButton(
                        onClick = {
                            val t = newTagInput.trim()
                            if (t.isNotEmpty()) {
                                controller.addCloudMyTag(t, watched = false, hidden = true) { ok, msg ->
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    if (ok) newTagInput = ""
                                }
                            }
                        },
                        enabled = !myTagsState.isSubmitting && newTagInput.isNotBlank(),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(40.dp),
                    ) { Text("云端隐藏 (Hide)", fontSize = 12.5.sp) }
                }
            }

            if (myTagsState.error.isNotBlank()) {
                Text(myTagsState.error, color = OledColors.Danger, fontSize = 12.sp)
            }

            when {
                myTagsState.isLoading && myTagsState.tags.isEmpty() -> {
                    Box(Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    }
                }
                myTagsState.tags.isEmpty() -> {
                    Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = "云端暂无 My Tags 规则，可在上方添加或在画廊详情长按任意标签加入",
                            color = OledColors.TextMuted,
                            fontSize = 12.sp,
                        )
                    }
                }
                else -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        myTagsState.tags.forEach { entry ->
                            val colon = entry.tagName.indexOf(':')
                            val zhLabel = if (colon > 0) {
                                translator.translateTag(entry.tagName.substring(0, colon), entry.tagName.substring(colon + 1))
                            } else entry.tagName
                            HitonseeSectionCard(
                                contentPadding = 11.dp,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            zhLabel,
                                            color = OledColors.TextPrimary,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            entry.tagName,
                                            color = OledColors.TextSecondary,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    HitonseeTagChip(
                                        label = "关注",
                                        selected = entry.watched,
                                        onClick = {
                                            if (!myTagsState.isSubmitting) {
                                                controller.toggleCloudMyTag(entry, watched = !entry.watched, hidden = entry.hidden) { _, msg ->
                                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        },
                                    )
                                    HitonseeTagChip(
                                        label = "隐藏",
                                        selected = entry.hidden,
                                        containerColor = if (entry.hidden) OledColors.Danger.copy(alpha = 0.18f) else null,
                                        contentColor = if (entry.hidden) OledColors.Danger else null,
                                        onClick = {
                                            if (!myTagsState.isSubmitting) {
                                                controller.toggleCloudMyTag(entry, watched = entry.watched, hidden = !entry.hidden) { _, msg ->
                                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        },
                                    )
                                    IconButton(
                                        onClick = {
                                            if (!myTagsState.isSubmitting) {
                                                controller.deleteCloudMyTag(entry.tagId) { _, msg ->
                                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        },
                                        modifier = Modifier.size(30.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.DeleteOutline,
                                            contentDescription = "删除",
                                            tint = OledColors.TextSecondary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

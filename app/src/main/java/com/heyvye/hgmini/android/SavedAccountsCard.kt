// SPDX-License-Identifier: GPL-3.0-only
package com.heyvye.hgmini

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.heyvye.hgmini.account.SavedAccount

/** Saved core account slots shown while in guest mode; one tap switches back without credentials. */
@Composable
internal fun SavedAccountsCard(
    accounts: List<SavedAccount>,
    busy: Boolean,
    onSwitch: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (accounts.isEmpty()) return
    val shape = RoundedCornerShape(22.dp)
    Surface(
        shape = shape,
        color = CardSurface,
        modifier = modifier.fillMaxWidth().border(1.dp, Line, shape).testTag("saved_accounts_card"),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("已保存账号", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text("无需验证码，点击即可切回账号", color = Muted, fontSize = 12.sp)
            }
            accounts.forEach { account ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Cream)
                        .clickable(enabled = !busy, role = Role.Button) { onSwitch(account.id) }
                        .testTag("saved_account_${account.id}")
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(SoftOrange)
                            .border(1.dp, AccentBorder, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        val initial = account.name.trim().firstOrNull()?.toString()
                        if (!initial.isNullOrBlank()) {
                            Text(initial, color = AccentInk, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }
                        AccountAvatarImage(account.avatarUrl)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = account.name.ifBlank { "红果用户" },
                            color = Ink,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (account.uid.isNotBlank()) "红果号 ${account.uid}" else "已保存账号",
                            color = Muted,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (account.active) {
                        Surface(shape = CircleShape, color = SoftOrange) {
                            Text(
                                "当前",
                                color = AccentInk,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    } else {
                        Text("切换", color = AccentInk, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
internal fun SwitchGuestDialog(
    visible: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    if (!visible) return
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(AppIcons.SwapHoriz, null, tint = AccentInk) },
        title = { Text("切换到游客模式？") },
        text = {
            Text(
                "当前账号会保留在本机，不会退出登录。切换后显示本地游客数据，之后可免密切回账号。",
                fontSize = 14.sp,
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.testTag("switch_guest_confirm")) {
                Text("切换游客")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

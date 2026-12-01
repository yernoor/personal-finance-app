package dev.yernur.moneytracker.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.yernur.moneytracker.data.Money
import dev.yernur.moneytracker.data.db.AccountEntity

private val TILE_SHAPE = RoundedCornerShape(18.dp)

private fun AccountEntity.shownTitle() = title.ifBlank { "Main" }

@Composable
private fun revealFade() = tween<Float>(if (LocalReduceMotion.current) 0 else 200)

/** An account's balance; for one hidden from the total, dots until [reveal]. */
@Composable
private fun AccountBalance(account: AccountEntity, balance: Long?, reveal: Boolean, style: TextStyle) {
    // Keyed by account: otherwise picking a hidden account would draw its balance in the fading-out text.
    key(account.uid) {
        Crossfade(account.ignoreInBalance && !reveal, animationSpec = revealFade(), label = "balance") { masked ->
            val text = if (masked) "•••• ${account.currencyCode}" else balance?.let { Money.format(it, account.currencyCode) } ?: account.currencyCode
            val spoken = if (masked) Modifier.semantics { contentDescription = "Balance hidden, ${account.currencyCode}" } else Modifier
            Text(text, spoken, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

/** The eye that shows or masks the balances of every hidden account. It fades in only while one is on screen ([visible]). */
@Composable
fun RevealButton(visible: Boolean, revealed: Boolean, onToggle: () -> Unit) {
    val action = if (revealed) "Hide hidden balances" else "Show hidden balances"
    AnimatedVisibility(visible, enter = fadeIn(revealFade()), exit = fadeOut(revealFade())) {
        IconButton({ if (visible) onToggle() }, Modifier.size(40.dp).semantics { contentDescription = action }.testTag("reveal-balances")) {
            Crossfade(revealed, animationSpec = revealFade(), label = "eye") { open ->
                Icon(
                    if (open) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff, null, Modifier.size(20.dp),
                    tint = if (open) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** One account as a tile: its icon, name and balance. [dimmed] marks the account the other side of a transfer already uses; a refused tap shakes it. */
@Composable
fun AccountTile(
    account: AccountEntity, balance: Long?, selected: Boolean, tag: String, modifier: Modifier = Modifier,
    dimmed: Boolean = false, rejection: Rejection? = null, ownHighlight: Boolean = true, reveal: Boolean = false, onClick: () -> Unit,
) {
    val shake = remember { Animatable(0f) }
    LaunchedEffect(rejection) {
        if (rejection?.uid == account.uid) for (x in listOf(-14f, 12f, -8f, 5f, 0f)) shake.animateTo(x, tween(45))
    }
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier.width(112.dp).graphicsLayer { translationX = shake.value }.alpha(if (dimmed) 0.42f else 1f).clip(TILE_SHAPE)
            .background(if (selected && ownHighlight) scheme.secondaryContainer else scheme.surface)
            .border(if (selected && ownHighlight) BorderStroke(2.dp, scheme.primary) else BorderStroke(1.dp, scheme.outlineVariant), TILE_SHAPE)
            .selectable(selected, role = Role.RadioButton, onClick = onClick).testTag(tag),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            IconBadge(account.icon, account.color, size = 40.dp)
            Text(account.shownTitle(), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            AccountBalance(account, balance, reveal, MaterialTheme.typography.labelSmall)
        }
        if (account.ignoreInBalance) Icon(Icons.Outlined.VisibilityOff, "Hidden from the total", Modifier.align(Alignment.TopEnd).padding(8.dp).size(16.dp), tint = scheme.onSurfaceVariant)
    }
}

private val TILE_WIDTH = 112.dp
private val TILE_GAP = 10.dp

/**
 * Every account as a scrolling row of tiles (transfers: From and To). [blockedUid] is the account the other side holds. The selection is
 * one highlight that slides sideways to the chosen tile, so a swap shows the two choices crossing over; it fades out while nothing is chosen.
 */
@Composable
fun AccountStrip(
    accounts: List<AccountEntity>, balances: Map<String, Long>, selected: String?, tagPrefix: String,
    blockedUid: String? = null, rejection: Rejection? = null, reveal: Boolean = false, onPick: (String) -> Unit,
) {
    val index = accounts.indexOfFirst { it.uid == selected }
    var lastIndex by remember { mutableStateOf(0) }
    if (index >= 0) lastIndex = index
    val x by animateDpAsState((TILE_WIDTH + TILE_GAP) * lastIndex, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), label = "tile-highlight")
    val alpha by animateFloatAsState(if (index >= 0) 1f else 0f, tween(200), label = "tile-highlight-alpha")
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.horizontalScroll(rememberScrollState()).height(IntrinsicSize.Min).padding(vertical = 4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(TILE_GAP)) {
            accounts.forEach { account ->
                AccountTile(
                    account, balances[account.uid], account.uid == selected, "$tagPrefix-${account.uid}",
                    dimmed = account.uid == blockedUid && account.uid != selected, rejection = rejection, ownHighlight = false, reveal = reveal,
                ) { onPick(account.uid) }
            }
        }
        Box(Modifier.offset(x = x).width(TILE_WIDTH).fillMaxHeight().alpha(alpha).clip(TILE_SHAPE).background(scheme.primary.copy(alpha = 0.14f)).border(2.dp, scheme.primary, TILE_SHAPE))
    }
}

/**
 * The account of an expense or income. With at most one visible account (or [compact]) (the others hidden from the total) it is one line showing the
 * chosen account, and a tap on it opens every account; picking one closes it again. With several visible accounts it is their row of
 * tiles, plus one tile that reveals the hidden ones.
 */
@Composable
fun AccountPicker(
    accounts: List<AccountEntity>, balances: Map<String, Long>, selected: String?, tagPrefix: String,
    /** Always the one-line form, however many accounts are visible (the Wallet payment sheet, where room is short). */
    compact: Boolean = false,
    reveal: Boolean = false,
    expandedState: MutableState<Boolean> = rememberSaveable { mutableStateOf(false) },
    onPick: (String) -> Unit,
) {
    var expanded by expandedState
    val visible = accounts.filter { !it.ignoreInBalance }
    val chosen = accounts.firstOrNull { it.uid == selected }
    if (compact || visible.size <= 1) {
        val turn by animateFloatAsState(if (expanded) 180f else 0f, tween(350), label = "account-chevron")
        Column {
            Row(
                Modifier.fillMaxWidth().clip(TILE_SHAPE).background(MaterialTheme.colorScheme.surface)
                    .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), TILE_SHAPE)
                    .clickable { expanded = !expanded }.padding(8.dp).testTag("$tagPrefix-line"),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (chosen != null) IconBadge(chosen.icon, chosen.color, size = 40.dp)
                Column(Modifier.weight(1f)) {
                    Text(chosen?.shownTitle() ?: "Choose an account", style = MaterialTheme.typography.bodyLarge)
                    if (chosen != null) AccountBalance(chosen, balances[chosen.uid], reveal, MaterialTheme.typography.bodySmall)
                }
                Icon(Icons.Outlined.ExpandMore, if (expanded) "Hide accounts" else "Show all accounts", Modifier.rotate(turn))
            }
            AnimatedVisibility(expanded, enter = expandVertically(tween(400)) + fadeIn(tween(250)), exit = shrinkVertically(tween(300)) + fadeOut(tween(200))) {
                AccountStrip(accounts, balances, selected, tagPrefix, reveal = reveal) { onPick(it); expanded = false }
            }
        }
    } else {
        val hidden = accounts.filter { it.ignoreInBalance }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            accounts.forEach { account ->
                val shown = !account.ignoreInBalance || expanded || account.uid == selected
                AnimatedVisibility(shown, enter = expandHorizontally(tween(350)) + fadeIn(tween(250)), exit = shrinkHorizontally(tween(300)) + fadeOut(tween(200))) {
                    Box(Modifier.padding(end = 10.dp)) { AccountTile(account, balances[account.uid], account.uid == selected, "$tagPrefix-${account.uid}", reveal = reveal) { onPick(account.uid) } }
                }
            }
            if (hidden.isNotEmpty()) Column(
                Modifier.width(88.dp).clip(TILE_SHAPE).border(BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), TILE_SHAPE)
                    .clickable { expanded = !expanded }.padding(12.dp).testTag("$tagPrefix-hidden-toggle"),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Icon(Icons.Outlined.VisibilityOff, null, Modifier.size(40.dp).padding(8.dp))
                Text(if (expanded) "Hide" else "Hidden", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelLarge)
                Text("${hidden.size} accounts", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

package dev.yernur.moneytracker.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.ui.draw.rotate
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.material.icons.outlined.Close
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import java.time.temporal.ChronoUnit
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.animation.EnterExitState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.yernur.moneytracker.data.AccentPalette
import dev.yernur.moneytracker.data.LedgerRepository
import dev.yernur.moneytracker.data.Money
import dev.yernur.moneytracker.data.TransactionDraft
import dev.yernur.moneytracker.data.TransferDraft
import dev.yernur.moneytracker.data.wealth.convertWithRates
import dev.yernur.moneytracker.data.wealth.rateLabel
import dev.yernur.moneytracker.data.wealth.updatedLabel
import kotlinx.coroutines.flow.first
import dev.yernur.moneytracker.data.db.AccountEntity
import dev.yernur.moneytracker.data.db.AppDatabase
import dev.yernur.moneytracker.data.db.CategoryEntity
import dev.yernur.moneytracker.data.db.TagEntity
import dev.yernur.moneytracker.data.db.TransactionType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class EntryKind { Expense, Income, Transfer }

/** A refused account pick: [side] is "from" or "to"; [count] makes a repeated tap on the same chip a new event. */
data class Rejection(val side: String, val uid: String, val count: Int)

data class EntryOptions(
    val accounts: List<AccountEntity> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val tags: List<TagEntity> = emptyList(),
)

/** Form state for adding or editing one transaction or transfer. `uid == null` means a new entry. */
class EntryViewModel(
    private val db: AppDatabase,
    private val ledger: LedgerRepository,
    private val uid: String?,
    initialKind: EntryKind,
    private val afterSave: suspend () -> Unit = {},
    /** Rates for the received amount of a transfer between currencies (bank over backup). */
    private val rates: suspend () -> Map<Pair<String, String>, Double> = { emptyMap() },
    /** When the bank rates were fetched (epoch millis), for the line under the received amount. */
    private val ratesUpdatedAt: () -> Long? = { null },
    private val today: () -> LocalDate = LocalDate::now,
) : ViewModel() {
    var kind by mutableStateOf(initialKind)
    var amount by mutableStateOf("")
        private set
    var toAmount by mutableStateOf("")
        private set
    var accountUid by mutableStateOf<String?>(null)
        private set
    var toAccountUid by mutableStateOf<String?>(null)
        private set
    /** The received amount was typed by the owner (or stored with the transfer), so the converted figure no longer overwrites it. */
    private var toAmountTyped = false

    /** "1 USD = 453.26 KZT · updated 04.11.2026 09:15" for the chosen pair of accounts; empty when there is nothing to show. */
    var rateNote by mutableStateOf("")
        private set
    var categoryUid by mutableStateOf<String?>(null)
    var date by mutableStateOf(today())
    var tagUids by mutableStateOf<Set<String>>(emptySet())
    var comment by mutableStateOf("")
    var error by mutableStateOf<String?>(null)
    val isEditing get() = uid != null
    /** A balance correction has no category; editing one must not force a choice. */
    private var uncategorizedOriginal = false

    val options: StateFlow<EntryOptions> = combine(
        db.accountDao().observeLive(), db.categoryDao().observeLive(), db.tagDao().observeLive(),
    ) { accounts, categories, tags ->
        EntryOptions(accounts.filter { it.isActive && !it.isArchived }, categories.filter { !it.isArchived }, tags)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EntryOptions())

    /** Current balance of every account in its own currency; the form shows the one that is selected. */
    val balances: StateFlow<Map<String, Long>> = db.accountDao().observeBalances()
        .map { list -> list.associate { it.uid to it.balance } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    init {
        viewModelScope.launch { if (uid == null) preselectAccount() else load(uid) }
    }

    /** The default account in imported backups has the literal uid "main" (docs/FORMAT.md). */
    private suspend fun preselectAccount() {
        val accounts = db.accountDao().getAll().filter { !it.isRemoved && it.isActive && !it.isArchived }
        accountUid = (accounts.firstOrNull { it.uid == "main" } ?: accounts.firstOrNull())?.uid
    }

    private suspend fun load(uid: String) {
        val tx = db.transactionDao().get(uid)
        if (tx != null) {
            kind = if (tx.type == TransactionType.Income) EntryKind.Income else EntryKind.Expense
            accountUid = tx.accountUid; categoryUid = tx.categoryUid
            uncategorizedOriginal = tx.categoryUid == null
            amount = tx.amountInAccountCurrency?.let(Money::editable).orEmpty()
            date = LocalDate.parse(tx.date); comment = tx.comment.orEmpty()
            tagUids = db.transactionDao().tagUidsOf(uid).toSet()
            return
        }
        db.transferDao().get(uid)?.let { t ->
            kind = EntryKind.Transfer
            accountUid = t.fromAccountUid; toAccountUid = t.toAccountUid
            amount = Money.editable(t.fromAmount); toAmount = t.toAmount?.let(Money::editable).orEmpty()
            toAmountTyped = toAmount.isNotEmpty()
            date = LocalDate.parse(t.date); comment = t.comment.orEmpty()
        }
    }

    fun changeAmount(text: String) { amount = text; fillReceived() }

    /** Typing a received amount keeps it; clearing the field hands it back to the calculation. */
    fun changeToAmount(text: String) { toAmount = text; toAmountTyped = text.isNotBlank(); fillReceived() }

    /** A different account means a different currency pair, so an earlier typed figure no longer applies. */
    fun pickAccount(uid: String) {
        if (kind == EntryKind.Transfer && uid == toAccountUid) return reject("from", uid)
        val before = currencyOf(accountUid)
        accountUid = uid; toAmountTyped = false; fillReceived()
        if (kind != EntryKind.Transfer) convertTypedAmount(before, currencyOf(uid))
    }

    /** The typed amount of an expense or income follows the chosen account into its currency (at the bank rate, as the transfer's received amount does). */
    private fun convertTypedAmount(from: String?, to: String?) {
        val typed = Money.parseMinor(amount)?.takeIf { it > 0 }
        if (typed == null || from == null || to == null || from == to) return
        val asked = amount
        viewModelScope.launch {
            val converted = convertWithRates(typed, from, to, rates())?.let(Money::editable)
            if (converted != null && amount == asked) amount = converted // the owner may have typed on meanwhile
        }
    }

    /** The clear button of the From block: the account is chosen again from nothing. */
    fun clearAccount() { accountUid = null; toAmountTyped = false; fillReceived() }

    fun clearToAccount() { toAccountUid = null; toAmountTyped = false; toAmount = ""; rateNote = "" }

    fun pickToAccount(uid: String) {
        if (uid == accountUid) return reject("to", uid)
        toAccountUid = uid; toAmountTyped = false; fillReceived()
    }

    /** A transfer cannot start and end at the same account: the tapped chip shakes instead of being selected. */
    var rejection by mutableStateOf<Rejection?>(null)
        private set

    private fun reject(side: String, uid: String) { rejection = Rejection(side, uid, (rejection?.count ?: 0) + 1) }

    /** Turns the transfer around: the accounts trade places, and so do the amounts when the currencies differ (each figure stays with its own currency). */
    fun swapAccounts() {
        val to = toAccountUid ?: return
        val from = accountUid ?: return
        val differentCurrencies = needsToAmount()
        accountUid = to
        toAccountUid = from
        if (differentCurrencies) {
            val sent = amount
            amount = toAmount
            toAmount = sent
            toAmountTyped = toAmount.isNotBlank()
        }
        fillReceived()
    }

    /** Call when the accounts or the account list change. */
    fun refreshRateNote() {
        val from = currencyOf(accountUid)
        val to = currencyOf(toAccountUid)
        if (kind != EntryKind.Transfer || from == null || to == null || from == to) { rateNote = ""; return }
        viewModelScope.launch {
            val label = rateLabel(from, to, rates())
            rateNote = if (label == null) "" else label + (ratesUpdatedAt()?.let { " · updated ${updatedLabel(it)}" } ?: "")
        }
    }

    /** Fills "Amount received" from the sent amount and the rates, while the owner has not typed it. Left empty when no rate is known. */
    private fun fillReceived() {
        if (kind != EntryKind.Transfer || toAmountTyped) return
        val sent = Money.parseMinor(amount)?.takeIf { it > 0 }
        val from = currencyOf(accountUid)
        val to = currencyOf(toAccountUid)
        if (sent == null || from == null || to == null || from == to) { toAmount = ""; return }
        val asked = amount
        viewModelScope.launch {
            val converted = convertWithRates(sent, from, to, rates())?.let(Money::editable).orEmpty()
            if (amount == asked && !toAmountTyped) toAmount = converted // the owner may have typed on meanwhile
        }
    }

    fun toggleTag(tagUid: String) { tagUids = if (tagUid in tagUids) tagUids - tagUid else tagUids + tagUid }

    fun addTag(name: String) {
        viewModelScope.launch { tagUids = tagUids + ledger.tagNamed(name).uid }
    }

    fun currencyOf(accountUid: String?): String? = options.value.accounts.firstOrNull { it.uid == accountUid }?.currencyCode

    fun needsToAmount(): Boolean =
        kind == EntryKind.Transfer && toAccountUid != null && currencyOf(accountUid) != currencyOf(toAccountUid)

    fun save(onDone: () -> Unit) {
        val minor = Money.parseMinor(amount)
        val account = accountUid
        val problem = when {
            minor == null || minor <= 0 -> "Enter an amount"
            account == null -> "Choose an account"
            kind == EntryKind.Transfer && toAccountUid == null -> "Choose the destination account"
            kind == EntryKind.Transfer && toAccountUid == account -> "Choose two different accounts"
            needsToAmount() && (Money.parseMinor(toAmount) ?: 0) <= 0 -> "Enter the received amount"
            kind != EntryKind.Transfer && categoryUid == null && !uncategorizedOriginal -> "Choose a category"
            else -> null
        }
        error = problem
        if (problem != null || minor == null || account == null) return
        viewModelScope.launch {
            if (kind == EntryKind.Transfer) {
                ledger.saveTransfer(TransferDraft(uid, account, toAccountUid!!, minor, Money.parseMinor(toAmount), date.toString(), comment))
            } else {
                val type = if (kind == EntryKind.Income) TransactionType.Income else TransactionType.Expense
                ledger.saveTransaction(TransactionDraft(uid, type, account, categoryUid, minor, date.toString(), comment, tagUids))
            }
            afterSave() // may post a spending warning
            onDone()
        }
    }

    fun delete(onDone: () -> Unit) {
        val id = uid ?: return
        viewModelScope.launch {
            if (kind == EntryKind.Transfer) ledger.deleteTransfer(id) else ledger.deleteTransaction(id)
            onDone()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EntryScreen(uid: String?, kind: EntryKind, onLeave: () -> Unit) {
    val vm = appViewModel(key = "entry-$uid-$kind") { EntryViewModel(it.db, it.ledger, uid, kind, it::afterLedgerChange, { it.fx.allRates.first() }, { it.settings.ratesUpdatedAt.value }, { it.newEntryDate() }) }
    val options by vm.options.collectAsStateWithLifecycle()
    val balances by vm.balances.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf(false) }
    // Not saveable, so hidden balances are masked again whenever the screen is rebuilt.
    var reveal by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { reveal = false } // the screen stays composed under the app lock
    var addingTag by remember { mutableStateOf(false) }
    val isTransfer = vm.kind == EntryKind.Transfer
    var swaps by remember { mutableStateOf(0) }
    LaunchedEffect(vm.accountUid, vm.toAccountUid, vm.kind, options.accounts) { vm.refreshRateNote() }
    val amountFocus = remember { FocusRequester() }
    // Leaving: the keyboard goes down in the same moment the screen starts to shrink, instead of waiting until the screen is gone. The bottom bar keeps
    // the height it had, so it does not slide down inside the shrinking screen (that was the second, clustered motion).
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val density = LocalDensity.current
    val bottomInset = WindowInsets.navigationBars.union(WindowInsets.ime)
    var frozenBottom by remember { mutableStateOf<Dp?>(null) }
    val onBack = {
        if (frozenBottom == null) frozenBottom = with(density) { bottomInset.getBottom(density).toDp() }
        focus.clearFocus()
        keyboard?.hide()
        onLeave()
    }
    // Fast entry: the keyboard opens right after the screen has finished arriving, not during it (both at once made the motion jerky).
    val arrival = LocalArrival.current
    LaunchedEffect(Unit) {
        if (vm.isEditing) return@LaunchedEffect
        if (arrival != null) snapshotFlow { arrival.currentState }.first { it == EnterExitState.Visible }
        amountFocus.requestFocus()
    }

    Scaffold(topBar = {
        AppTopBar(
            title = { Text(if (vm.isEditing) "Edit" else "Add") },
            navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
            actions = {
                if (vm.isEditing) IconButton({ confirmDelete = true }, modifier = Modifier.testTag("delete")) { Icon(Icons.Outlined.Delete, "Delete") }
            },
        )
    }, bottomBar = {
        // Always visible: pinned to the bottom of the screen and lifted above the keyboard.
        Column(Modifier.fillMaxWidth().then(frozenBottom?.let { Modifier.padding(bottom = it) } ?: Modifier.windowInsetsPadding(bottomInset)).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            vm.error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("error")) }
            Button({ vm.save(onBack) }, modifier = Modifier.fillMaxWidth().testTag("save")) { Text(if (vm.isEditing) "Save" else "Add") }
        }
    }) { padding ->
        // Editing keeps the entry's own kind: a transaction can swap Income/Expense, a transfer stays a transfer.
        val kinds = when {
            !vm.isEditing -> EntryKind.entries
            isTransfer -> listOf(EntryKind.Transfer)
            else -> listOf(EntryKind.Expense, EntryKind.Income)
        }
        val swipe = rememberSwipeSteps()
        // Swipe or tap: the kinds slide like every other switch (SwipeSteps); what is typed stays.
        Column(
            Modifier.padding(padding).padding(horizontal = 16.dp).swipeSteps(swipe, canGo = { by -> kinds.getOrNull(kinds.indexOf(vm.kind) + by) != null }) { by -> kinds.getOrNull(kinds.indexOf(vm.kind) + by)?.also { vm.kind = it } != null }
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (kinds.size > 1) SlidingSegmented( // a transfer being edited has nothing to switch to
                kinds.map { it.name }, kinds.indexOf(vm.kind), kinds.map { "kind-$it" },
                { i -> if (kinds[i] != vm.kind) swipe.go(i - kinds.indexOf(vm.kind), { (kinds[i] != vm.kind).also { vm.kind = kinds[i] } }) },
            )
            Column(Modifier.swipeShift(swipe), verticalArrangement = Arrangement.spacedBy(16.dp)) {

            // The received amount of a transfer between currencies sits right under the sent one and slides down out of it.
            Column {
                AmountField(
                    vm.amount, vm::changeAmount, if (isTransfer) "Amount sent" else "Amount", vm.currencyOf(vm.accountUid).orEmpty(), "amount",
                    Modifier.focusRequester(amountFocus),
                )
                AnimatedVisibility(
                    isTransfer && vm.needsToAmount(),
                    enter = expandVertically(tween(350)) + slideInVertically(tween(350)) { -it / 2 } + fadeIn(tween(300)),
                    exit = shrinkVertically(tween(250)) + slideOutVertically(tween(250)) { -it / 2 } + fadeOut(tween(200)),
                ) {
                    Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AmountField(vm.toAmount, vm::changeToAmount, "Amount received", vm.currencyOf(vm.toAccountUid).orEmpty(), "to-amount")
                        if (vm.rateNote.isNotEmpty()) {
                            Text(vm.rateNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("to-amount-rate"))
                        }
                    }
                }
            }

            if (isTransfer) {
                AccountLabel("From account", vm.accountUid != null, "clear-from", vm::clearAccount) { RevealButton(options.accounts.any { it.ignoreInBalance }, reveal) { reveal = !reveal } }
                AccountStrip(options.accounts, balances, vm.accountUid, "from", blockedUid = vm.toAccountUid, rejection = vm.rejection?.takeIf { it.side == "from" }, reveal = reveal, onPick = vm::pickAccount)
            } else {
                val expanded = rememberSaveable { mutableStateOf(false) }
                val hiddenOnScreen = options.accounts.any { it.ignoreInBalance && (expanded.value || it.uid == vm.accountUid) }
                LaunchedEffect(hiddenOnScreen) { if (!hiddenOnScreen) reveal = false }
                AccountLabel("Account") { RevealButton(hiddenOnScreen, reveal) { reveal = !reveal } }
                AccountPicker(options.accounts, balances, vm.accountUid, "account", reveal = reveal, expandedState = expanded, onPick = vm::pickAccount)
            }
            if (isTransfer) {
                SwapDivider(swaps, enabled = vm.accountUid != null && vm.toAccountUid != null) { swaps++; vm.swapAccounts() }
                AccountLabel("To account", vm.toAccountUid != null, "clear-to", vm::clearToAccount)
                AccountStrip(options.accounts, balances, vm.toAccountUid, "to", blockedUid = vm.accountUid, rejection = vm.rejection?.takeIf { it.side == "to" }, reveal = reveal, onPick = vm::pickToAccount)
            } else {
                val type = if (vm.kind == EntryKind.Income) TransactionType.Income else TransactionType.Expense
                Text("Category", style = MaterialTheme.typography.labelLarge)
                val all = options.categories.filter { it.type == type }
                var expanded by rememberSaveable { mutableStateOf(false) }
                val shown = visibleCategories(all, expanded, vm.categoryUid)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    shown.forEach { category ->
                        CategoryTile(category, selected = vm.categoryUid == category.uid) { vm.categoryUid = category.uid }
                    }
                    if (all.size > COLLAPSED_CATEGORIES) ExpandTile(expanded, Modifier.width(76.dp)) { expanded = !expanded }
                }
            }

            DateSegmented(vm.date, today = LocalDate.now()) { vm.date = it }

            if (!isTransfer) {
                Text("Tags", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    options.tags.forEach { tag ->
                        FilterChip(tag.uid in vm.tagUids, { vm.toggleTag(tag.uid) }, label = { Text(tag.name) })
                    }
                    AssistChip({ addingTag = true }, label = { Text("Add tag") }, leadingIcon = { Icon(Icons.Outlined.Add, null) })
                }
            }

            OutlinedTextField(vm.comment, { vm.comment = it }, label = { Text("Comment") }, modifier = Modifier.fillMaxWidth().testTag("comment"))
            }
        }
    }

    if (addingTag) TextInputDialog("New tag", "", { addingTag = false }) { vm.addTag(it); addingTag = false }
    if (confirmDelete) ConfirmDialog("Delete this entry?", "Delete", { confirmDelete = false }) { confirmDelete = false; vm.delete(onBack) }
}

/** The label above an account block, with its clear button (if [onClear]) and then [trailing] at the right. The button fades instead of appearing, so the row never changes height and nothing below it moves. */
@Composable
private fun AccountLabel(text: String, hasAccount: Boolean = false, clearTag: String = "", onClear: (() -> Unit)? = null, trailing: @Composable () -> Unit = {}) {
    val alpha by animateFloatAsState(if (hasAccount) 1f else 0f, tween(200), label = "clear-alpha")
    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        if (onClear != null) IconButton(onClear, enabled = hasAccount, modifier = Modifier.size(40.dp).alpha(alpha).testTag(clearTag)) { Icon(Icons.Outlined.Close, "Clear $text", Modifier.size(20.dp)) }
        trailing()
    }
}

/** The swap button, centered between the From and To blocks on a thin rule: a tonal circle with a clear outline that turns over (with a small overshoot) each time it swaps. */
@Composable
private fun SwapDivider(swaps: Int, enabled: Boolean, onSwap: () -> Unit) {
    val turn by animateFloatAsState(swaps * 180f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow), label = "swap-turn")
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        HorizontalDivider(Modifier.weight(1f))
        Box(
            Modifier.size(48.dp).alpha(if (enabled) 1f else 0.4f).clip(CircleShape).background(scheme.secondaryContainer).border(1.5.dp, scheme.primary, CircleShape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onSwap).testTag("swap-accounts"),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Outlined.SwapVert, "Swap accounts", Modifier.size(26.dp).rotate(turn), tint = scheme.primary) }
        HorizontalDivider(Modifier.weight(1f))
    }
}

/** Decimal field with a calculator button (tags: `<tag>` for the field, `<tag>-calc` for the button). */
@Composable
private fun AmountField(value: String, onChange: (String) -> Unit, label: String, currency: String, tag: String, modifier: Modifier = Modifier) {
    var calculating by remember { mutableStateOf(false) }
    OutlinedTextField(
        value, onChange, label = { Text(label) }, singleLine = true,
        suffix = { Text(currency) },
        trailingIcon = { IconButton({ calculating = true }, modifier = Modifier.testTag("$tag-calc")) { Icon(Icons.Outlined.Calculate, "Calculator") } },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier.fillMaxWidth().testTag(tag),
    )
    if (calculating) CalculatorSheet(value, { onChange(it); calculating = false }, { calculating = false })
}

/** The "create" tile of a grid: a plus drawn in the current icon style (accent colored), same size and label as a category tile. */
@Composable
fun CreateTile(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.width(76.dp).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        IconBadge("add", AccentPalette.KEYS.first(), size = 48.dp) // the first palette slot sits exactly on the accent hue
        TileLabel(label)
    }
}

/** Category lists start collapsed to this many icons, followed by an expand tile. */
const val COLLAPSED_CATEGORIES = 7

/** The categories to draw: all when [expanded], else the first [COLLAPSED_CATEGORIES] (a selected one beyond them goes first and the rest shift right, so it stays visible). */
fun visibleCategories(all: List<CategoryEntity>, expanded: Boolean, selectedUid: String?): List<CategoryEntity> {
    if (expanded || all.size <= COLLAPSED_CATEGORIES) return all
    val head = all.take(COLLAPSED_CATEGORIES)
    val selected = all.firstOrNull { it.uid == selectedUid }
    return if (selected == null || selected in head) head else listOf(selected) + head.dropLast(1)
}

/** The tile after the collapsed categories: expands the list, or collapses it again. */
@Composable
fun ExpandTile(expanded: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.clickable(onClick = onClick).testTag("category-expand"), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
        }
        Text(if (expanded) "Less" else "More", style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun CategoryTile(category: CategoryEntity, selected: Boolean, modifier: Modifier = Modifier, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    Column(
        modifier.width(76.dp).combinedClickable(onLongClick = onLongClick, onClick = onClick).testTag("category-${category.uid}"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        IconBadge(
            category.icon, category.color, size = 48.dp,
            ringColor = if (selected) MaterialTheme.colorScheme.primary else null,
        )
        TileLabel(category.title)
    }
}

/** A grid tile's name: up to two centred lines, breaking between words (hyphenating a word too long for one line) before it ellipsizes. */
@Composable
fun TileLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text, modifier, style = MaterialTheme.typography.labelMedium.copy(hyphens = Hyphens.Auto, lineBreak = LineBreak.Heading),
        textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
    )
}

/**
 * Today, yesterday or two days ago as a sliding selector, and a calendar segment for any other day: it opens the month in place, and picking a
 * day closes it and shows that day (as "Nov 9") in the last segment.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateSegmented(date: LocalDate, today: LocalDate, onPick: (LocalDate) -> Unit) {
    var calendar by rememberSaveable { mutableStateOf(false) }
    val daysBack = ChronoUnit.DAYS.between(date, today).toInt()
    val quick = daysBack in 0..2
    val selected = if (calendar || !quick) 3 else daysBack
    Text("Date", style = MaterialTheme.typography.labelLarge)
    SlidingSegmented(
        listOf("Today", "Yesterday", "2 days ago", if (quick) "" else date.format(DateTimeFormatter.ofPattern("MMM d"))), selected, List(4) { "date-$it" },
        { index -> if (index == 3) calendar = !calendar else { calendar = false; onPick(today.minusDays(index.toLong())) } },
        icons = mapOf(3 to Icons.Outlined.CalendarMonth),
    )
    AnimatedVisibility(calendar, enter = expandVertically(tween(400)) + fadeIn(tween(250)), exit = shrinkVertically(tween(300)) + fadeOut(tween(200))) {
        val state = rememberDatePickerState(initialSelectedDateMillis = date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
        LaunchedEffect(state.selectedDateMillis) {
            val picked = state.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
            if (picked != null && picked != date) { onPick(picked); calendar = false }
        }
        DatePicker(state, title = null, headline = null, showModeToggle = false, modifier = Modifier.testTag("date-calendar"))
    }
}

package com.anodomino.lifemino.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.anodomino.lifemino.core.*
import com.anodomino.lifemino.data.*
import java.math.BigDecimal
import java.time.*
import java.time.format.DateTimeFormatter

@Composable
fun Figure(label: String, amount: BigDecimal, currency: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified, bare: Boolean = false) = Column(modifier) {
    Quiet(label); Text(Amounts.show(amount, currency).let { if (bare) it.replace("$currency ", "") else it }, style = MaterialTheme.typography.titleMedium, color = color)
}

private val expenseIdeas = listOf("Food", "Transport", "Rent", "Home", "Health", "Phone and internet", "Clothes", "Family", "Fun", "Education", "Gifts")
private val incomeIdeas = listOf("Salary", "Business", "Gift", "Interest", "Sale")

@Composable
private fun rememberMoneyCategories(kind: String): List<String> {
    val core = LocalCore.current
    return produceState(emptyList<String>(), kind) {
        value = (core.db.money().allTransactions().filter { it.kind == kind && it.category.isNotBlank() }.groupingBy { it.category }.eachCount().entries.sortedByDescending { it.value }.map { it.key } + if (kind == "income") incomeIdeas else expenseIdeas).distinctBy { it.lowercase() }
    }.value
}

@Composable
fun CurrencyInput(value: String, onChange: (String) -> Unit, label: String = "Currency") {
    var open by rememberSaveable { mutableStateOf(false) }
    var search by rememberSaveable { mutableStateOf("") }
    OutlinedButton({ open = true; search = "" }, Modifier.height(56.dp), shape = MaterialTheme.shapes.medium, contentPadding = PaddingValues(horizontal = 14.dp)) { Text(value, style = MaterialTheme.typography.titleMedium); Icon(Icons.Rounded.ArrowDropDown, label) }
    if (open) {
        val all = remember { java.util.Currency.getAvailableCurrencies().filter { it.defaultFractionDigits >= 0 && !it.displayName.contains(Regex("\\d{4}")) }.sortedBy { it.displayName } }
        AlertDialog({ open = false }, { TextButton({ open = false }) { Text("Cancel") } }, title = { Text(label) }, text = {
            Column { Input(search, { search = it }, "Search")
                androidx.compose.foundation.lazy.LazyColumn(Modifier.height(320.dp).padding(top = 8.dp)) {
                    items(all.filter { TextSearch.matches(search, it.displayName, it.currencyCode) }, { it.currencyCode }) { c ->
                        Row(Modifier.fillMaxWidth().clickable { onChange(c.currencyCode); open = false }.padding(vertical = 12.dp), Arrangement.spacedBy(12.dp)) { Text(c.currencyCode, Modifier.width(48.dp), style = MaterialTheme.typography.titleSmall); Text(c.displayName, style = MaterialTheme.typography.bodyLarge) }
                    }
                }
            }
        })
    }
}

@Composable
private fun AmountInput(amount: String, onAmount: (String) -> Unit, currency: String, onCurrency: ((String) -> Unit)?, label: String = "Amount") = Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
    Input(amount, onAmount, label, Modifier.weight(1f), number = true)
    Box(Modifier.padding(top = 6.dp)) { if (onCurrency != null) CurrencyInput(currency, onCurrency) else Text(currency, style = MaterialTheme.typography.titleMedium) }
}
private fun BigDecimal.editable() = java.text.NumberFormat.getNumberInstance().apply { isGroupingUsed = false; maximumFractionDigits = 8 }.format(this)

@Composable
fun MoneyPage() {
    val core = LocalCore.current; val nav = LocalNav.current; val settings = LocalSettings.current; val money = core.db.money()
    val transactions = remember { money.transactions() }.seen(); val savings = remember { money.savings() }.seen(); val contributions = remember { money.contributions() }.seen()
    val investments = remember { money.investments() }.seen(); val loans = remember { money.loans() }.seen(); val repayments = remember { money.repayments() }.seen()
    val budgets = remember { money.budgets() }.seen(); val repeating = remember { money.repeating() }.seen()
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    var month by rememberSaveable { mutableStateOf(LocalDate.now().withDayOfMonth(1)) }
    val today = today()
    if (transactions == null || savings == null || contributions == null || investments == null || loans == null || repayments == null || budgets == null || repeating == null) { Page("Money", back = false) {}; return }
    val used = (listOf(settings.currency) + transactions.map { it.currency } + savings.map { it.currency } + investments.map { it.currency } + loans.map { it.currency }).distinct()
    val currency = chosen?.takeIf { it in used } ?: settings.currency
    val entries = transactions.map { it.entry() }
    val setAside = savings.filter { it.currency == currency }.flatMap { s -> contributions.filter { it.savingId == s.id } }.map { it.amount }.total()
    val position = MoneyPosition(entries, currency, setAside, investments.filter { it.currency == currency }.map { Holding(it.cost, it.value, it.returns, it.paidFromBalance) }, loans.filter { it.currency == currency }.map { it.status(repayments, today) })
    Page("Money", back = false, add = { nav.go("transaction/new") }, addText = "Record", top = {
        Column(Modifier.fillMaxWidth().padding(16.dp, 0.dp, 16.dp, 20.dp)) {
                    Text("Balance", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onHeadQuiet)
                    Text(Amounts.show(position.balance, currency), style = MaterialTheme.typography.displaySmall.copy(fontSize = 38.sp, lineHeight = 44.sp))
                    if (setAside.signum() > 0) Text("${Amounts.show(position.available, currency)} free, ${Amounts.show(setAside, currency)} saved for goals", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onHeadQuiet)
                    if (position.netWorth.compareTo(position.balance) != 0) {
                        HorizontalDivider(Modifier.padding(vertical = 14.dp), color = MaterialTheme.colorScheme.onHead.copy(alpha = .35f), thickness = 1.5.dp)
                        Text("Everything together", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onHeadQuiet)
                        Text(Amounts.show(position.netWorth, currency), style = MaterialTheme.typography.titleLarge)
                        Text(listOfNotNull(position.investments.takeIf { it.signum() > 0 }?.let { "investments ${Amounts.show(it, currency)}" }, position.owedToMe.takeIf { it.signum() > 0 }?.let { "owed to you ${Amounts.show(it, currency)}" }, position.owedByMe.takeIf { it.signum() > 0 }?.let { "you owe ${Amounts.show(it, currency)}" }).joinToString(", ").let { "With $it" }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onHeadQuiet)
                    }
                }
    }) {
        if (used.size > 1) item("currencies") { Choices(used, currency, { it }) { chosen = it } }
        if (transactions.isEmpty()) item("start") { Empty(Icons.Rounded.AccountBalanceWallet, "Know where it goes", "Start with the money you have now, then record what comes in and goes out.", "Add a starting balance") { nav.go("transaction/opening") } }
        else {
            val report = MoneyReport(entries, currency, month..month.plusMonths(1).minusDays(1))
            item("month") {
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy")), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    IconButton({ month = month.minusMonths(1) }) { Icon(Icons.Rounded.ChevronLeft, "Month before") }
                    IconButton({ month = month.plusMonths(1) }, enabled = month < today.withDayOfMonth(1)) { Icon(Icons.Rounded.ChevronRight, "Month after") }
                }
                Tile {
                    Row { Figure("In", report.income, currency, Modifier.weight(1f), MaterialTheme.colorScheme.incoming, bare = true); Figure("Out", report.expenses, currency, Modifier.weight(1f), bare = true); Figure("Left", report.balance, currency, Modifier.weight(1f), bare = true) }
                    if (report.byCategory.isNotEmpty()) HorizontalDivider(Modifier.padding(vertical = 14.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    report.byCategory.take(6).forEachIndexed { i, (category, amount) ->
                        val budget = budgets.firstOrNull { it.currency == currency && it.category.equals(category, true) }
                        Column(Modifier.padding(top = if (i == 0) 0.dp else 12.dp)) {
                            Row { Text(category.ifEmpty { "Without category" }, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge); Text(Amounts.show(amount, currency), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium) }
                            Bar(amount.divide(report.byCategory.first().second.max(BigDecimal.ONE), java.math.MathContext.DECIMAL32).toFloat(), Modifier.padding(top = 5.dp))
                            if (budget != null) Quiet(if (amount > budget.amount) "${Amounts.show(amount - budget.amount, currency)} over the budget" else "${Amounts.show(budget.amount - amount, currency)} left in the budget", Modifier.padding(top = 3.dp))
                        }
                    }
                }
            }
            item("recent-head") { Heading("Latest", "All") { nav.go("transactions") } }
            item("recent") { Tile(padding = 0.dp) { transactions.take(5).forEach { TransactionRow(it) } } }
        }
        item("parts-head") { Heading("Plan ahead") }
        item("parts") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val open = loans.filter { it.settledDay == null }
                Line("Budgets", if (budgets.isEmpty()) "Set a limit for a category" else many(budgets.size, "category", "categories"), Icons.Rounded.DonutLarge, { nav.go("budgets") })
                Line("Savings", if (savings.isEmpty()) "Put money aside for something" else many(savings.size, "savings goal"), Icons.Rounded.Savings, { nav.go("savings") })
                Line("Lent and borrowed", if (open.isEmpty()) "Remember who owes whom" else "${open.size} open", Icons.Rounded.Handshake, { nav.go("loans") })
                Line("Repeating payments", if (repeating.isEmpty()) "Rent, salary and subscriptions" else "Next: ${repeating.first().nextDay.inside(today)}", Icons.Rounded.EventRepeat, { nav.go("repeating") })
                Line("Investments", if (investments.isEmpty()) "Keep an eye on their value" else many(investments.size, "investment"), Icons.AutoMirrored.Rounded.TrendingUp, { nav.go("investments") })
            }
        }
    }
}

@Composable
private fun TransactionRow(t: Transaction) {
    val nav = LocalNav.current
    val income = t.kind != "expense"
    Row(Modifier.fillMaxWidth().clickable { nav.go("transaction/${t.id}") }.padding(16.dp, 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Icon(when (t.kind) { "income" -> Icons.Rounded.SouthWest; "expense" -> Icons.Rounded.NorthEast; else -> Icons.Rounded.Flag }, MoneyKind.of(t.kind).title, Modifier.size(20.dp), tint = if (income) MaterialTheme.colorScheme.incoming else MaterialTheme.colorScheme.tertiary)
        Column(Modifier.weight(1f)) { Text(t.category.ifEmpty { MoneyKind.of(t.kind).title }, style = MaterialTheme.typography.bodyLarge); Quiet(listOfNotNull(t.day.short(), t.notes.ifEmpty { null }, if (t.repeatingId != null) "repeating" else null).joinToString(" · "), lines = 1) }
        Text((if (income) "+" else "−") + Amounts.show(t.amount, t.currency), style = MaterialTheme.typography.titleSmall, color = if (income) MaterialTheme.colorScheme.incoming else MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
fun TransactionsPage() {
    val core = LocalCore.current; val actions = LocalActions.current; val context = LocalContext.current
    val list = remember { core.db.money().transactions() }.seen()
    var search by rememberSaveable { mutableStateOf("") }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) actions.run({ actions.say("Saved. You can open it in a spreadsheet.") }) {
            val rows = listOf(listOf("Day", "Kind", "Amount", "Currency", "Category", "Notes")) + core.db.money().allTransactions().map { listOf(it.day.toString(), MoneyKind.of(it.kind).title, Amounts.text(if (it.kind == "expense") -it.amount else it.amount), it.currency, it.category, it.notes) }
            core.backup.writeTo(uri, ("\uFEFF" + Csv.text(rows)).encodeToByteArray())
        }
    }
    Page("Transactions", actions = { IconButton({ export.launch("Lifemino-money-${LocalDate.now()}.csv") }) { Icon(Icons.Rounded.IosShare, "Save as a spreadsheet file") } }) {
        item { Input(search, { search = it }, "Search") }
        val shown = list?.filter { TextSearch.matches(search, it.category, it.notes, Amounts.text(it.amount), it.currency) } ?: return@Page
        if (shown.isEmpty()) item { Empty(Icons.Rounded.SearchOff, "Nothing found", "Try another word.") }
        shown.groupBy { YearMonth.from(it.day) }.forEach { (month, group) ->
            item(month.toString()) { Heading(month.format(DateTimeFormatter.ofPattern("MMMM yyyy"))) }
            items(group, { it.id }) { Tile(padding = 0.dp) { TransactionRow(it) } }
        }
    }
}

@Composable
fun TransactionPage(id: String) = Loaded(id, load = { core ->
    if (id == "new" || id == "opening") Transaction(kind = if (id == "new") "expense" else "opening", amount = BigDecimal.ZERO, currency = core.settings.now().currency, day = LocalDate.now()) else core.db.money().transaction(id)
}) { t ->
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current
    val isNew = id == "new" || id == "opening"
    var kind by rememberSaveable { mutableStateOf(t.kind) }
    var amount by rememberSaveable { mutableStateOf(if (isNew) "" else t.amount.editable()) }
    var currency by rememberSaveable { mutableStateOf(t.currency) }
    var category by rememberSaveable { mutableStateOf(t.category) }
    var notes by rememberSaveable { mutableStateOf(t.notes) }
    var day by rememberSaveable { mutableStateOf(t.day) }
    Form(if (isNew) "Record" else "Transaction", onSave = { actions.run(nav.back) { core.store.save(t.copy(kind = kind, amount = Amounts.parse(Amounts.checked(amount, currency))!!, currency = currency, category = if (kind == "opening") "" else category, notes = notes, day = day)) } },
        onDelete = if (isNew) null else { { actions.run({ nav.back(); actions.undo("Transaction deleted") { core.store.save(t) } }) { core.store.deleteTransaction(t.id) } } }, deleteText = "Delete this transaction?") {
        Choices(MoneyKind.entries, MoneyKind.of(kind), { it.title }) { kind = it.key }
        AmountInput(amount, { amount = it }, currency, { currency = it })
        if (kind != "opening") CategoryInput(category, { category = it }, rememberMoneyCategories(kind)) else Quiet("The money you already had when you began. It is not counted as income.")
        DayInput("Day", day, required = true) { day = it!! }
        Input(notes, { notes = it }, "Notes")
    }
}

@Composable
fun RepeatingPage() {
    val core = LocalCore.current; val nav = LocalNav.current
    val list = remember { core.db.money().repeating() }.seen()
    Page("Repeating payments", add = { nav.go("repeating/new") }) {
        if (list?.isEmpty() == true) item { Empty(Icons.Rounded.EventRepeat, "Set once, recorded every time", "Lifemino writes these down by itself on the right day.", "Add one") { nav.go("repeating/new") } }
        items(list.orEmpty(), { it.id }) { p -> Line(p.category.ifEmpty { MoneyKind.of(p.kind).title }, "${Recurrence.parse(p.recurrence)?.title} · next ${p.nextDay.inside()}", if (p.kind == "income") Icons.Rounded.SouthWest else Icons.Rounded.NorthEast, { nav.go("repeating/${p.id}") }) { Text(Amounts.show(p.amount, p.currency), style = MaterialTheme.typography.titleSmall) } }
    }
}

@Composable
fun RepeatingEditPage(id: String) = Loaded(id, load = { core ->
    if (id == "new") RepeatingPayment(kind = "expense", amount = BigDecimal.ZERO, currency = core.settings.now().currency, recurrence = "monthly/1", nextDay = LocalDate.now()) else core.db.money().allRepeating().firstOrNull { it.id == id }
}) { p ->
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current
    val isNew = id == "new"
    var kind by rememberSaveable { mutableStateOf(p.kind) }
    var amount by rememberSaveable { mutableStateOf(if (isNew) "" else p.amount.editable()) }
    var currency by rememberSaveable { mutableStateOf(p.currency) }
    var category by rememberSaveable { mutableStateOf(p.category) }
    var rule by rememberSaveable { mutableStateOf(p.recurrence) }
    var next by rememberSaveable { mutableStateOf(p.nextDay) }
    var remind by rememberSaveable { mutableStateOf(p.remind) }
    val ask = rememberNotificationRequest()
    Form(if (isNew) "New repeating payment" else "Repeating payment", onSave = { actions.run(nav.back) {
        val parsed = Recurrence.parse(rule)!!.let { if (next != p.nextDay) it.copy(anchorDay = null) else it }
        core.store.save(p.copy(kind = kind, amount = Amounts.parse(Amounts.checked(amount, currency))!!, currency = currency, category = category, recurrence = parsed.stored, nextDay = next, remind = remind))
    } }, onDelete = if (isNew) null else { { actions.run(nav.back) { core.store.deleteRepeating(p.id) } } }, deleteText = "Stop this payment? What was already recorded stays.") {
        Choices(listOf(MoneyKind.EXPENSE, MoneyKind.INCOME), MoneyKind.of(kind), { it.title }) { kind = it.key }
        AmountInput(amount, { amount = it }, currency, { currency = it })
        CategoryInput(category, { category = it }, rememberMoneyCategories(kind), "What is it for?")
        DayInput("Next on", next, required = true) { next = it!! }
        RecurrenceInput(Recurrence.parse(rule), always = true) { if (it != null) rule = it.stored }
        Toggle("Remind me the day before", null, remind) { remind = it; if (it) ask() }
    }
}

@Composable
fun BudgetsPage() {
    val core = LocalCore.current; val actions = LocalActions.current; val settings = LocalSettings.current
    val budgets = remember { core.db.money().budgets() }.seen(); val transactions = remember { core.db.money().transactions() }.seen()
    var editing by remember { mutableStateOf<Budget?>(null) }
    val today = today()
    val new = { editing = Budget(category = "", amount = BigDecimal.ZERO, currency = settings.currency) }
    Page("Budgets", add = new) {
        if (budgets == null || transactions == null) return@Page
        if (budgets.isEmpty()) item { Empty(Icons.Rounded.DonutLarge, "A limit you choose", "Decide how much a category may cost each month. Lifemino shows what is left.", "Set a budget") { new() } } else item { Quiet(today.format(DateTimeFormatter.ofPattern("MMMM yyyy"))) }
        items(budgets, { it.id }) { b ->
            val spent = MoneyReport(transactions.map { it.entry() }, b.currency, today.withDayOfMonth(1)..today.withDayOfMonth(today.lengthOfMonth())).byCategory.filter { it.first.equals(b.category, true) }.map { it.second }.total()
            Tile(onClick = { editing = b }) {
                Row { Text(b.category, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); Text(Amounts.show(b.amount, b.currency), style = MaterialTheme.typography.titleSmall) }
                Bar(spent.divide(b.amount, java.math.MathContext.DECIMAL32).toFloat(), Modifier.padding(vertical = 8.dp), if (spent > b.amount) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                Quiet(if (spent > b.amount) "${Amounts.show(spent - b.amount, b.currency)} over" else "${Amounts.show(b.amount - spent, b.currency)} left")
            }
        }
    }
    editing?.let { b ->
        var category by remember(b) { mutableStateOf(b.category) }; var amount by remember(b) { mutableStateOf(if (b.category.isEmpty()) "" else b.amount.editable()) }; var currency by remember(b) { mutableStateOf(b.currency) }
        EditDialog(if (b.category.isEmpty()) "New budget" else "Budget", { editing = null }, { actions.run({ editing = null }) { core.store.save(b.copy(category = category, amount = Amounts.parse(Amounts.checked(amount, currency))!!, currency = currency)) } },
            if (b.category.isEmpty()) null else { { actions.run({ editing = null }) { core.store.deleteBudget(b.id) } } }) {
            CategoryInput(category, { category = it }, rememberMoneyCategories("expense")); AmountInput(amount, { amount = it }, currency, { currency = it }, "Each month")
        }
    }
}

@Composable
fun EditDialog(title: String, close: () -> Unit, save: () -> Unit, delete: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) = AlertDialog(close, { Button(save) { Text("Save") } },
    dismissButton = { Row { if (delete != null) TextButton(delete) { Text("Delete", color = MaterialTheme.colorScheme.error) }; TextButton(close) { Text("Cancel") } } }, title = { Text(title) },
    text = { Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp), content = content) })

@Composable
fun SavingsPage() {
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current; val settings = LocalSettings.current
    val savings = remember { core.db.money().savings() }.seen(); val contributions = remember { core.db.money().contributions() }.seen()
    var adding by rememberSaveable { mutableStateOf(false) }
    Page("Savings", add = { adding = true }) {
        if (savings == null || contributions == null) return@Page
        if (savings.isEmpty()) item { Empty(Icons.Rounded.Savings, "Save for something good", "Name it, set the amount and add a little whenever you can.", "Start saving") { adding = true } }
        items(savings, { it.id }) { s ->
            val saved = contributions.filter { it.savingId == s.id }.map { it.amount }.total()
            Tile(onClick = { nav.go("saving/${s.id}") }) {
                Row { Text(s.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); if (saved >= s.target) Icon(Icons.Rounded.EmojiEvents, "Reached", tint = MaterialTheme.colorScheme.primary) }
                Bar(saved.divide(s.target, java.math.MathContext.DECIMAL32).toFloat(), Modifier.padding(vertical = 8.dp))
                Quiet("${Amounts.show(saved, s.currency)} of ${Amounts.show(s.target, s.currency)}" + (s.targetDay?.let { " · by ${it.inside()}" } ?: ""))
            }
        }
    }
    if (adding) SavingDialog(Saving(title = "", target = BigDecimal.ZERO, currency = settings.currency)) { adding = false }
}

@Composable
private fun SavingDialog(s: Saving, close: () -> Unit) {
    val core = LocalCore.current; val actions = LocalActions.current; val nav = LocalNav.current
    val isNew = s.title.isEmpty()
    var title by rememberSaveable { mutableStateOf(s.title) }; var target by rememberSaveable { mutableStateOf(if (isNew) "" else s.target.editable()) }; var currency by rememberSaveable { mutableStateOf(s.currency) }; var day by rememberSaveable { mutableStateOf(s.targetDay) }
    EditDialog(if (isNew) "Save for" else "Savings goal", close, { actions.run(close) { core.store.save(s.copy(title = title, target = Amounts.parse(Amounts.checked(target, currency))!!, currency = currency, targetDay = day)) } }, if (isNew) null else { { actions.run({ close(); nav.back() }) { core.store.deleteSaving(s.id) } } }) {
        // Changing the currency later would change the meaning of what was already saved.
        Input(title, { title = it }, "What for?"); AmountInput(target, { target = it }, currency, if (isNew) { { currency = it } } else null, "Goal"); DayInput("By", day, none = "No date") { day = it }
    }
}

@Composable
fun SavingPage(id: String) {
    val core = LocalCore.current; val actions = LocalActions.current
    val s = (remember { core.db.money().savings() }.seen() ?: return).firstOrNull { it.id == id }
    val list = remember { core.db.money().contributions() }.seen()?.filter { it.savingId == id } ?: return
    var editing by rememberSaveable { mutableStateOf(false) }; var adding by rememberSaveable { mutableStateOf<Int?>(null) }
    Page(s?.title ?: "Savings", actions = { if (s != null) IconButton({ editing = true }) { Icon(Icons.Rounded.Edit, "Edit") } }) {
        if (s == null) return@Page
        val saved = list.map { it.amount }.total()
        item { Tile { Text(Amounts.show(saved, s.currency), style = MaterialTheme.typography.displaySmall); Quiet("of ${Amounts.show(s.target, s.currency)}"); Bar(saved.divide(s.target, java.math.MathContext.DECIMAL32).toFloat(), Modifier.padding(top = 14.dp))
            val rest = s.target - saved
            if (s.targetDay != null && rest.signum() > 0) { val months = maxOf(1, java.time.temporal.ChronoUnit.MONTHS.between(LocalDate.now(), s.targetDay)); Quiet("${Amounts.show(rest.divide(BigDecimal(months), 2, java.math.RoundingMode.UP), s.currency)} a month would reach it by ${s.targetDay.inside()}", Modifier.padding(top = 10.dp)) } } }
        item { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Button({ adding = 1 }, Modifier.weight(1f)) { Text("Put aside") }; OutlinedButton({ adding = -1 }, Modifier.weight(1f), enabled = saved.signum() > 0) { Text("Take out") } } }
        items(list, { it.id }) { c -> Line((if (c.amount.signum() > 0) "+" else "") + Amounts.show(c.amount, s.currency), c.day.short(), if (c.amount.signum() > 0) Icons.Rounded.SouthWest else Icons.Rounded.NorthEast) { IconButton({ actions.run({ actions.undo("Deleted") { core.store.save(c) } }) { core.store.deleteContribution(c.id) } }) { Icon(Icons.Rounded.Close, "Delete") } } }
    }
    if (editing && s != null) SavingDialog(s) { editing = false }
    val sign = adding
    if (sign != null && s != null) AmountDialog(if (sign > 0) "Put aside" else "Take out", s.currency, { adding = null }) { amount, day -> core.store.save(Contribution(savingId = id, amount = amount.multiply(BigDecimal(sign)), day = day)) }
}

@Composable
private fun AmountDialog(title: String, currency: String, close: () -> Unit, save: suspend (BigDecimal, LocalDate) -> Unit) {
    val actions = LocalActions.current
    var amount by rememberSaveable { mutableStateOf("") }; var day by rememberSaveable { mutableStateOf(LocalDate.now()) }
    EditDialog(title, close, { actions.run(close) { save(Amounts.parse(Amounts.checked(amount, currency))!!, day) } }) { AmountInput(amount, { amount = it }, currency, null); DayInput("Day", day, required = true) { day = it!! } }
}

@Composable
fun InvestmentsPage() {
    val core = LocalCore.current; val nav = LocalNav.current
    val list = remember { core.db.money().investments() }.seen()
    Page("Investments", add = { nav.go("investment/new") }, actions = { IconButton({ nav.go("growth") }) { Icon(Icons.Rounded.Calculate, "What if I save every month?") } }) {
        if (list?.isEmpty() == true) item { Empty(Icons.AutoMirrored.Rounded.TrendingUp, "Watch it grow, or not", "Write down what you paid and update the value now and then. Lifemino uses no market data.", "Add an investment") { nav.go("investment/new") } }
        items(list.orEmpty(), { it.id }) { i ->
            val gain = i.value + i.returns - i.cost
            Tile(onClick = { nav.go("investment/${i.id}") }) {
                Row { Text(i.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); Text(Amounts.show(i.value, i.currency), style = MaterialTheme.typography.titleSmall) }
                val percent = if (i.cost.signum() > 0) gain.multiply(BigDecimal(100)).divide(i.cost, 1, java.math.RoundingMode.HALF_EVEN).toPlainString() + "%" else ""
                Text((if (gain.signum() >= 0) "+" else "") + Amounts.show(gain, i.currency) + " · $percent", style = MaterialTheme.typography.bodyMedium, color = if (gain.signum() >= 0) MaterialTheme.colorScheme.incoming else MaterialTheme.colorScheme.error)
                Quiet("Value of ${i.valuedDay.inside()}")
            }
        }
        item { Line("What if…?", "See how saving every month could add up", Icons.Rounded.Calculate, { nav.go("growth") }) }
    }
}

@Composable
fun InvestmentPage(id: String) = Loaded(id, load = { core ->
    if (id == "new") Investment(name = "", cost = BigDecimal.ZERO, value = BigDecimal.ZERO, returns = BigDecimal.ZERO, currency = core.settings.now().currency, purchasedDay = LocalDate.now(), valuedDay = LocalDate.now()) else core.db.money().allInvestments().firstOrNull { it.id == id }
}) { i ->
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current
    val isNew = id == "new"
    var name by rememberSaveable { mutableStateOf(i.name) }; var currency by rememberSaveable { mutableStateOf(i.currency) }
    var cost by rememberSaveable { mutableStateOf(if (isNew) "" else i.cost.editable()) }; var value by rememberSaveable { mutableStateOf(if (isNew) "" else i.value.editable()) }; var returns by rememberSaveable { mutableStateOf(if (i.returns.signum() == 0) "" else i.returns.editable()) }
    var day by rememberSaveable { mutableStateOf(i.purchasedDay) }; var paid by rememberSaveable { mutableStateOf(i.paidFromBalance) }; var notes by rememberSaveable { mutableStateOf(i.notes) }
    Form(if (isNew) "New investment" else "Investment", onSave = { actions.run(nav.back) {
        val c = Amounts.parse(Amounts.checked(cost, currency))!!; val v = if (value.isBlank()) c else Amounts.parse(Amounts.checked(value, currency, zeroAllowed = true))!!
        core.store.save(i.copy(name = name, cost = c, value = v, returns = if (returns.isBlank()) BigDecimal.ZERO else Amounts.parse(Amounts.checked(returns, currency, zeroAllowed = true))!!, currency = currency, purchasedDay = day, valuedDay = if (v.compareTo(i.value) != 0) LocalDate.now() else i.valuedDay, paidFromBalance = paid, notes = notes))
    } }, onDelete = if (isNew) null else { { actions.run(nav.back) { core.store.deleteInvestment(i.id) } } }, deleteText = "Delete this investment?") {
        Input(name, { name = it }, "Name", hint = "For example: savings bond"); AmountInput(cost, { cost = it }, currency, { currency = it }, "What you paid"); AmountInput(value, { value = it }, currency, null, "Value now")
        AmountInput(returns, { returns = it }, currency, null, "Paid out to you so far"); DayInput("Bought on", day, required = true) { day = it!! }
        Toggle("Paid from my balance", "Takes the price out of the balance", paid) { paid = it }; Input(notes, { notes = it }, "Notes", lines = 2)
    }
}

@Composable
fun GrowthPage() {
    val currency = LocalSettings.current.currency
    var initial by rememberSaveable { mutableStateOf("0") }; var monthly by rememberSaveable { mutableStateOf("100") }; var years by rememberSaveable { mutableFloatStateOf(10f) }; var rate by rememberSaveable { mutableStateOf("5") }; var inflation by rememberSaveable { mutableStateOf("3") }
    Page("What if…?") {
        item { Quiet("This is only arithmetic with the numbers you choose. It is not advice, and nobody can promise a return.") }
        item { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { AmountInput(initial, { initial = it }, currency, null, "At the start"); AmountInput(monthly, { monthly = it }, currency, null, "Every month")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Input(rate, { rate = it }, "Growth, % a year", Modifier.weight(1f), number = true); Input(inflation, { inflation = it }, "Inflation, %", Modifier.weight(1f), number = true) }
            Text(many(years.toInt(), "year"), style = MaterialTheme.typography.titleMedium); Slider(years, { years = it }, valueRange = 1f..40f, steps = 38) } }
        val values = listOf(initial, monthly, rate, inflation).map { Amounts.typed(it) }
        if (values.any { it == null || it.abs() > BigDecimal("1000000000") }) item { Quiet("Please fill in all four numbers.") }
        else item {
            val last = GrowthSimulation.run(values[0]!!, values[1]!!, years.toInt(), values[2]!!, values[3]!!, 12).last()
            Tile(color = MaterialTheme.colorScheme.primaryContainer) { Quiet("After ${many(last.number, "year")}"); Text(Amounts.show(last.value, currency), style = MaterialTheme.typography.displaySmall); Text("You paid in ${Amounts.show(last.paidIn, currency)}", Modifier.padding(top = 8.dp)); Text("In today's money: ${Amounts.show(last.valueToday, currency)}") }
        }
    }
}

@Composable
fun LoansPage() {
    val core = LocalCore.current; val nav = LocalNav.current
    val loans = remember { core.db.money().loans() }.seen(); val repayments = remember { core.db.money().repayments() }.seen(); val today = today()
    Page("Lent and borrowed", add = { nav.go("loan-edit/new") }) {
        if (loans == null || repayments == null) return@Page
        if (loans.isEmpty()) item { Empty(Icons.Rounded.Handshake, "Nothing forgotten", "Write down money you lent or borrowed, with a reminder if you like. It is never counted as income or an expense.", "Add one") { nav.go("loan-edit/new") } }
        for ((title, group) in listOf("You lent" to loans.filter { it.lent && it.settledDay == null }, "You borrowed" to loans.filter { !it.lent && it.settledDay == null }, "Settled" to loans.filter { it.settledDay != null })) {
            if (group.isEmpty()) continue
            item(title) { Heading(title) }
            items(group, { it.id }) { loan ->
                val status = loan.status(repayments, today)
                Tile(onClick = { nav.go("loan/${loan.id}") }) {
                    Row { Text(loan.person, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); Text(Amounts.show(if (loan.settledDay == null) status.outstanding else loan.amount, loan.currency), style = MaterialTheme.typography.titleSmall) }
                    if (loan.settledDay == null) { if (status.progress > 0) Bar(status.progress, Modifier.padding(vertical = 8.dp)); loan.dueDay?.let { if (it < today) Text("Was due ${it.inside(today)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.tertiary) else Quiet("Due ${it.inside(today)}") } } else Quiet("Settled ${loan.settledDay.inside(today)}")
                }
            }
        }
    }
}

@Composable
fun LoanPage(id: String) {
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current; val today = today()
    val loan = (remember { core.db.money().loans() }.seen() ?: return).firstOrNull { it.id == id }
    val repayments = remember { core.db.money().repayments() }.seen()?.filter { it.loanId == id } ?: return
    var paying by rememberSaveable { mutableStateOf(false) }
    Page(loan?.person ?: "Not found", actions = { if (loan != null) IconButton({ nav.go("loan-edit/$id") }) { Icon(Icons.Rounded.Edit, "Edit") } }) {
        if (loan == null) { item { Empty(Icons.Rounded.SearchOff, "This is no longer here", "It may have been deleted.") }; return@Page }
        val status = loan.status(repayments, today)
        item { Tile {
            Quiet(if (loan.settledDay != null) "Settled ${loan.settledDay.inside(today)}" else if (loan.lent) "Still to come back" else "Still to pay back"); Text(Amounts.show(status.outstanding, loan.currency), style = MaterialTheme.typography.displaySmall); Bar(status.progress, Modifier.padding(vertical = 12.dp))
            Row { Figure(if (loan.lent) "You lent" else "You borrowed", loan.amount, loan.currency, Modifier.weight(1f)); if (status.interest.signum() > 0) Figure("Interest", status.interest, loan.currency, Modifier.weight(1f)); Figure("Paid back", status.repaid, loan.currency, Modifier.weight(1f)) }
            Quiet(listOfNotNull("Since ${loan.startDay.inside(today)}", loan.dueDay?.let { "due ${it.inside(today)}" }).joinToString(" · "), Modifier.padding(top = 10.dp)); if (loan.notes.isNotEmpty()) Text(loan.notes, Modifier.padding(top = 8.dp))
        } }
        item { if (loan.settledDay == null) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Button({ paying = true }, Modifier.weight(1f)) { Text("Add a payment") }; OutlinedButton({ actions.run { core.store.save(loan.copy(settledDay = today)) } }, Modifier.weight(1f)) { Text("Settled") } } else OutlinedButton({ actions.run { core.store.save(loan.copy(settledDay = null)) } }, Modifier.fillMaxWidth()) { Text("Open it again") } }
        items(repayments, { it.id }) { r -> Line(Amounts.show(r.amount, loan.currency), r.day.short(today), Icons.Rounded.Payments) { IconButton({ actions.run({ actions.undo("Payment deleted") { core.store.save(r) } }) { core.store.deleteRepayment(r.id) } }) { Icon(Icons.Rounded.Close, "Delete payment") } } }
    }
    if (paying && loan != null) AmountDialog("Payment", loan.currency, { paying = false }) { amount, day -> core.store.save(Repayment(loanId = id, amount = amount, day = day)) }
}

@Composable
fun LoanEditPage(id: String) = Loaded(id, load = { core -> if (id == "new") Loan(person = "", lent = true, amount = BigDecimal.ZERO, currency = core.settings.now().currency, startDay = LocalDate.now()) else core.db.money().allLoans().firstOrNull { it.id == id } }) { l ->
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current
    val isNew = id == "new"
    var person by rememberSaveable { mutableStateOf(l.person) }; var lent by rememberSaveable { mutableStateOf(l.lent) }; var amount by rememberSaveable { mutableStateOf(if (isNew) "" else l.amount.editable()) }; var currency by rememberSaveable { mutableStateOf(l.currency) }
    var interest by rememberSaveable { mutableStateOf(l.interestKind) }; var percent by rememberSaveable { mutableStateOf(if (l.percent.signum() == 0) "" else l.percent.editable()) }
    var start by rememberSaveable { mutableStateOf(l.startDay) }; var due by rememberSaveable { mutableStateOf(l.dueDay) }; var remind by rememberSaveable { mutableStateOf(l.reminderDays) }; var affects by rememberSaveable { mutableStateOf(l.affectsBalance) }; var notes by rememberSaveable { mutableStateOf(l.notes) }
    val ask = rememberNotificationRequest()
    Form(if (isNew) "Lent or borrowed" else "Edit", onSave = { actions.run(nav.back) {
        val rate = if (interest == "none") BigDecimal.ZERO else Amounts.typed(percent)?.takeIf { it.signum() > 0 && it <= BigDecimal(1000) } ?: throw InputProblem("Please enter the interest in percent.")
        core.store.save(l.copy(person = person, lent = lent, amount = Amounts.parse(Amounts.checked(amount, currency))!!, currency = currency, interestKind = interest, percent = rate, startDay = start, dueDay = due, reminderDays = if (due == null) null else remind, affectsBalance = affects, notes = notes))
    } }, onDelete = if (isNew) null else { { actions.run({ nav.back(); nav.back() }) { core.store.deleteLoan(l.id) } } }, deleteText = "Delete this with all its payments?") {
        Choices(listOf(true, false), lent, { if (it) "I lent" else "I borrowed" }) { lent = it }
        Input(person, { person = it }, if (lent) "To whom?" else "From whom?"); AmountInput(amount, { amount = it }, currency, { currency = it }); DayInput("Since", start, required = true) { start = it!! }; DayInput("Due", due, none = "No date") { due = it }
        if (due != null) Column { Text("Reminder", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant); Choices(listOf(null, 0, 1, 2, 7), remind, { when (it) { null -> "None"; 0 -> "On the day"; 1 -> "1 day before"; else -> "$it days before" } }) { remind = it; if (it != null) ask() } }
        Column { Text("Interest", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant); Choices(InterestKind.entries, InterestKind.of(interest), { it.title }) { interest = it.key } }
        if (interest != "none") Input(percent, { percent = it }, "Percent", number = true)
        Toggle("Part of my balance", "Switch this off if the money never went through what you record here", affects) { affects = it }
        Input(notes, { notes = it }, "Notes", lines = 2)
    }
}

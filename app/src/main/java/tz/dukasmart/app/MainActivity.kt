package tz.dukasmart.app

import android.os.Bundle
import org.json.JSONObject
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dao = StoreDatabase.get(this).dao()
        setContent { DukaSmartApp(dao) }
    }
}

private enum class Tab(val label: String) {
    HOME("Home"), SALES("Sales"), STOCK("Stock"), CUSTOMERS("Customers"), MORE("More")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DukaSmartApp(dao: StoreDao) {
    var tab by remember { mutableStateOf(Tab.HOME) }
    var dialog by remember { mutableStateOf("") }
    val products by dao.products().collectAsStateWithLifecycle(emptyList())
    val sales by dao.sales().collectAsStateWithLifecycle(emptyList())
    val customers by dao.customers().collectAsStateWithLifecycle(emptyList())
    val expenses by dao.expenses().collectAsStateWithLifecycle(emptyList())
    val todayStart = remember { java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() }
    val todaySales by dao.salesSince(todayStart).collectAsStateWithLifecycle(0L)
    val todayExpenses by dao.expensesSince(todayStart).collectAsStateWithLifecycle(0L)
    val lowStock by dao.lowStockCount().collectAsStateWithLifecycle(0)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var notice by remember { mutableStateOf("") }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("Could not open backup file")
                val root = JSONObject(raw)
                require(root.optString("format") == "DukaSmartTZ-backup-v1") { "Unsupported backup file" }
                val pArray = root.getJSONArray("products")
                val sArray = root.getJSONArray("sales")
                val cArray = root.getJSONArray("customers")
                val eArray = root.getJSONArray("expenses")
                val restoredProducts = (0 until pArray.length()).map { i ->
                    val o = pArray.getJSONObject(i)
                    Product(o.optLong("id"), o.optString("name"), o.optString("sku"), o.optString("category", "General"), o.optInt("quantity"), o.optLong("buyPrice"), o.optLong("sellPrice"))
                }
                val restoredSales = (0 until sArray.length()).map { i ->
                    val o = sArray.getJSONObject(i)
                    Sale(o.optLong("id"), o.optString("productName"), o.optInt("quantity"), o.optLong("unitPrice"), o.optLong("total"), o.optLong("createdAt"))
                }
                val restoredCustomers = (0 until cArray.length()).map { i ->
                    val o = cArray.getJSONObject(i)
                    Customer(o.optLong("id"), o.optString("name"), o.optString("phone"), o.optLong("balance"))
                }
                val restoredExpenses = (0 until eArray.length()).map { i ->
                    val o = eArray.getJSONObject(i)
                    Expense(o.optLong("id"), o.optString("title"), o.optLong("amount"), o.optLong("createdAt"))
                }
                scope.launch { dao.restoreBackup(restoredProducts, restoredSales, restoredCustomers, restoredExpenses); notice = "Backup restored successfully." }
            }.onFailure { notice = "Restore failed: ${it.localizedMessage}" }
        }
    }
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) {
            val csv = buildString {
                appendLine("Date,Product,Quantity,Unit Price TZS,Total TZS")
                sales.forEach { sale ->
                    appendLine("\"${sale.createdAt}\",\"${sale.productName.replace("\"", "\"\"")}\",${sale.quantity},${sale.unitPrice},${sale.total}")
                }
            }
            runCatching { context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(csv) } }
                .onSuccess { notice = "Sales CSV exported." }
                .onFailure { notice = "Export failed: ${it.localizedMessage}" }
        }
    }
    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            val backup = buildString {
                append("{\"format\":\"DukaSmartTZ-backup-v1\",\"createdAt\":${System.currentTimeMillis()},")
                append("\"products\":[")
                append(products.joinToString(",") { "{\"id\":${it.id},\"name\":\"${jsonEscape(it.name)}\",\"sku\":\"${jsonEscape(it.sku)}\",\"category\":\"${jsonEscape(it.category)}\",\"quantity\":${it.quantity},\"buyPrice\":${it.buyPrice},\"sellPrice\":${it.sellPrice}}" })
                append("],\"sales\":[")
                append(sales.joinToString(",") { "{\"id\":${it.id},\"productName\":\"${jsonEscape(it.productName)}\",\"quantity\":${it.quantity},\"unitPrice\":${it.unitPrice},\"total\":${it.total},\"createdAt\":${it.createdAt}}" })
                append("],\"customers\":[")
                append(customers.joinToString(",") { "{\"id\":${it.id},\"name\":\"${jsonEscape(it.name)}\",\"phone\":\"${jsonEscape(it.phone)}\",\"balance\":${it.balance}}" })
                append("],\"expenses\":[")
                append(expenses.joinToString(",") { "{\"id\":${it.id},\"title\":\"${jsonEscape(it.title)}\",\"amount\":${it.amount},\"createdAt\":${it.createdAt}}" })
                append("]}")
            }
            runCatching { context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(backup) } }
                .onSuccess { notice = "Backup file exported. Keep it somewhere safe." }
                .onFailure { notice = "Backup failed: ${it.localizedMessage}" }
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(
        primary = androidx.compose.ui.graphics.Color(0xFFD4AF37),
        secondary = androidx.compose.ui.graphics.Color(0xFFE8D48A),
        background = androidx.compose.ui.graphics.Color(0xFF101114),
        surface = androidx.compose.ui.graphics.Color(0xFF1B1D22)
    )) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Column {
                        Text("DUKASMART TZ", fontWeight = FontWeight.Bold)
                        Text("Business management • TZS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
                )
            },
            bottomBar = {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    Tab.entries.forEach { item ->
                        NavigationBarItem(
                            selected = tab == item,
                            onClick = { tab = item },
                            icon = { Icon(when(item) {
                                Tab.HOME -> Icons.Default.Home
                                Tab.SALES -> Icons.Default.PointOfSale
                                Tab.STOCK -> Icons.Default.Inventory2
                                Tab.CUSTOMERS -> Icons.Default.People
                                Tab.MORE -> Icons.Default.MoreHoriz
                            }, contentDescription = item.label) },
                            label = { Text(item.label) }
                        )
                    }
                }
            },
            snackbarHost = { SnackbarHost(remember { SnackbarHostState() }) }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
                if (notice.isNotBlank()) {
                    Card(Modifier.fillMaxWidth().padding(top = 8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(notice, Modifier.weight(1f))
                            TextButton(onClick = { notice = "" }) { Text("OK") }
                        }
                    }
                }
                when (tab) {
                    Tab.HOME -> HomeScreen(todaySales, todayExpenses, products.size, lowStock, sales.size)
                    Tab.STOCK -> StockScreen(products, onAdd = { dialog = "product" }, onSell = { p ->
                        if (p.quantity > 0) scope.launch {
                            dao.completeSale(p, 1)
                            notice = "Sale recorded: ${p.name}"
                        } else notice = "This product is out of stock."
                    })
                    Tab.SALES -> SalesScreen(sales, products, onSell = { p ->
                        if (p.quantity > 0) scope.launch {
                            dao.completeSale(p, 1)
                            notice = "Sale recorded: ${p.name}"
                        } else notice = "This product is out of stock."
                    })
                    Tab.CUSTOMERS -> CustomersScreen(customers, onAdd = { dialog = "customer" }, onDebt = { customer, amount ->
                        scope.launch { dao.addCustomerDebt(customer.id, amount); notice = "Customer balance updated." }
                    }, onPayment = { customer, amount ->
                        scope.launch { dao.recordCustomerPayment(customer.id, amount); notice = "Customer payment recorded." }
                    })
                    Tab.MORE -> MoreScreen(expenses, todaySales, todayExpenses, onExpense = { dialog = "expense" }, onReports = { tab = Tab.HOME }, onExportCsv = { csvLauncher.launch("DukaSmart-sales.csv") }, onBackup = { backupLauncher.launch("DukaSmart-backup.json") })
                }
            }
        }
    }

    when (dialog) {
        "product" -> ProductDialog(onDismiss = { dialog = "" }, onSave = { p ->
            scope.launch { dao.addProduct(p); notice = "Product saved." }; dialog = ""
        })
        "expense" -> ExpenseDialog(onDismiss = { dialog = "" }, onSave = { e ->
            scope.launch { dao.addExpense(e); notice = "Expense saved." }; dialog = ""
        })
        "customer" -> CustomerDialog(onDismiss = { dialog = "" }, onSave = { c ->
            scope.launch { dao.addCustomer(c); notice = "Customer saved." }; dialog = ""
        })
    }
}

@Composable
private fun HomeScreen(sales: Long, expenses: Long, productCount: Int, lowStock: Int, salesCount: Int) {
    LazyColumn(contentPadding = PaddingValues(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Today's overview", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricCard("Sales today", money(sales), Modifier.weight(1f))
                MetricCard("Expenses today", money(expenses), Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricCard("Estimated balance", money(sales - expenses), Modifier.weight(1f))
                MetricCard("Products", productCount.toString(), Modifier.weight(1f))
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.WarningAmber, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Low stock", fontWeight = FontWeight.SemiBold)
                        Text("$lowStock product(s) at 5 units or below", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        item { Text("Quick facts", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
        item { Text("$salesCount recent sale(s) shown in sales history.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        item { Text("Your records are stored on this device. Back up your phone regularly.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun MetricCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun StockScreen(products: List<Product>, onAdd: () -> Unit, onSell: (Product) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Inventory", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Button(onClick = onAdd) { Icon(Icons.Default.Add, null); Text("Add product") }
        }
        if (products.isEmpty()) EmptyState("No products yet", "Add your first product to start tracking stock.")
        else LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(products, key = { it.id }) { p ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, fontWeight = FontWeight.SemiBold)
                            Text("${p.category} • Stock: ${p.quantity} • Sell: ${money(p.sellPrice)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (p.sku.isNotBlank()) Text("SKU: ${p.sku}", style = MaterialTheme.typography.labelSmall)
                        }
                        TextButton(onClick = { onSell(p) }, enabled = p.quantity > 0) { Text("Sell 1") }
                    }
                }
            }
        }
    }
}

@Composable
private fun SalesScreen(sales: List<Sale>, products: List<Product>, onSell: (Product) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Text("Sales", Modifier.padding(top = 14.dp, bottom = 8.dp), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("Tap a product below to record a one-unit cash sale.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 10.dp)) {
            item { Text("Quick checkout", style = MaterialTheme.typography.titleMedium) }
            items(products, key = { "p${it.id}" }) { p ->
                ListRow(p.name, "Available: ${p.quantity} • ${money(p.sellPrice)}", action = {
                    TextButton(enabled = p.quantity > 0, onClick = { onSell(p) }) { Text("Sell") }
                })
            }
            item { Divider(); Text("Recent sales", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleMedium) }
            if (sales.isEmpty()) item { Text("No sales recorded yet.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(sales, key = { "s${it.id}" }) { s ->
                ListRow(s.productName, "${s.quantity} × ${money(s.unitPrice)} • ${dateTime(s.createdAt)}", money(s.total))
            }
        }
    }
}

@Composable
private fun CustomersScreen(customers: List<Customer>, onAdd: () -> Unit, onDebt: (Customer, Long) -> Unit, onPayment: (Customer, Long) -> Unit) {
    var selected by remember { mutableStateOf<Customer?>(null) }
    var paymentMode by remember { mutableStateOf(false) }
    var amount by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Customers", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Button(onClick = onAdd) { Icon(Icons.Default.Add, null); Text("Add") }
        }
        if (customers.isEmpty()) EmptyState("No customers yet", "Save customer details and track outstanding balances.")
        else LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(customers, key = { it.id }) { c ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        Text(c.name, fontWeight = FontWeight.SemiBold)
                        Text(c.phone.ifBlank { "No phone number" }, style = MaterialTheme.typography.bodySmall)
                        Text("Outstanding: ${money(c.balance)}", color = MaterialTheme.colorScheme.primary)
                        Row {
                            TextButton(onClick = { selected = c; amount = ""; paymentMode = false }) { Text("Add debt") }
                            TextButton(onClick = { selected = c; amount = ""; paymentMode = true }, enabled = c.balance > 0) { Text("Record payment") }
                        }
                    }
                }
            }
        }
    }
    selected?.let { c ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(if (paymentMode) "Record payment for ${c.name}" else "Add debt for ${c.name}") },
            text = { OutlinedTextField(amount, { amount = it }, label = { Text("Amount (TZS)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)) },
            confirmButton = { TextButton(onClick = {
                amount.toLongOrNull()?.takeIf { it > 0 }?.let { if (paymentMode) onPayment(c, it) else onDebt(c, it) }
                selected = null
            }) { Text(if (paymentMode) "Record payment" else "Save debt") } },
            dismissButton = { TextButton(onClick = { selected = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun MoreScreen(expenses: List<Expense>, sales: Long, totalExpenses: Long, onExpense: () -> Unit, onReports: () -> Unit, onExportCsv: () -> Unit, onBackup: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Text("More", Modifier.padding(top = 14.dp, bottom = 12.dp), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Button(onClick = onExpense, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Add, null); Text("Record expense") }
        OutlinedButton(onClick = onExportCsv, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.FileDownload, null); Text("Export sales CSV") }
        OutlinedButton(onClick = onBackup, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Backup, null); Text("Create JSON backup") }
        OutlinedButton(onClick = { restoreLauncher.launch(arrayOf("application/json", "text/*")) }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Restore, null); Text("Restore JSON backup") }
        Card(Modifier.fillMaxWidth().padding(top = 12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp)) {
                Text("Today's summary", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("Sales: ${money(sales)}")
                Text("Expenses: ${money(totalExpenses)}")
                Text("Difference: ${money(sales - totalExpenses)}", color = MaterialTheme.colorScheme.primary)
            }
        }
        Text("Recent expenses", Modifier.padding(top = 18.dp, bottom = 8.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (expenses.isEmpty()) Text("No expenses recorded.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        else LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(expenses, key = { it.id }) { e -> ListRow(e.title, dateTime(e.createdAt), money(e.amount)) }
        }
        Spacer(Modifier.height(16.dp))
        Text("DukaSmart TZ • Version 1.0.0", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Offline-first local database. No account required.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ListRow(title: String, subtitle: String, trailing: String? = null, action: (@Composable () -> Unit)? = null) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (trailing != null) Text(trailing, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            action?.invoke()
        }
    }
}

@Composable
private fun EmptyState(title: String, description: String) {
    Column(Modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Default.Inventory2, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(42.dp))
        Spacer(Modifier.height(10.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ProductDialog(onDismiss: () -> Unit, onSave: (Product) -> Unit) {
    var name by remember { mutableStateOf("") }
    var sku by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("General") }
    var quantity by remember { mutableStateOf("1") }
    var buy by remember { mutableStateOf("") }
    var sell by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add product") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { name = it }, label = { Text("Product name *") }, singleLine = true)
            OutlinedTextField(sku, { sku = it }, label = { Text("SKU / code") }, singleLine = true)
            OutlinedTextField(category, { category = it }, label = { Text("Category") }, singleLine = true)
            OutlinedTextField(quantity, { quantity = it }, label = { Text("Opening stock *") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
            OutlinedTextField(buy, { buy = it }, label = { Text("Buying price (TZS) *") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
            OutlinedTextField(sell, { sell = it }, label = { Text("Selling price (TZS) *") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
        } },
        confirmButton = { TextButton(enabled = name.isNotBlank() && (quantity.toIntOrNull() ?: -1) >= 0 && (buy.toLongOrNull() ?: -1) >= 0 && (sell.toLongOrNull() ?: 0) > 0, onClick = {
            onSave(Product(name = name.trim(), sku = sku.trim(), category = category.trim().ifBlank { "General" }, quantity = quantity.toInt(), buyPrice = buy.toLong(), sellPrice = sell.toLong()))
        }) { Text("Save product") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ExpenseDialog(onDismiss: () -> Unit, onSave: (Expense) -> Unit) {
    var title by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Record expense") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(title, { title = it }, label = { Text("Expense description") })
            OutlinedTextField(amount, { amount = it }, label = { Text("Amount (TZS)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        } },
        confirmButton = { TextButton(enabled = title.isNotBlank() && (amount.toLongOrNull() ?: 0) > 0, onClick = { onSave(Expense(title = title.trim(), amount = amount.toLong())) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun CustomerDialog(onDismiss: () -> Unit, onSave: (Customer) -> Unit) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add customer") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { name = it }, label = { Text("Customer name") })
            OutlinedTextField(phone, { phone = it }, label = { Text("Phone number") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
        } },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onSave(Customer(name = name.trim(), phone = phone.trim())) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun money(value: Long): String = "TZS " + NumberFormat.getNumberInstance(Locale("en", "TZ")).format(value)
private fun dateTime(value: Long): String = SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(value))

private fun jsonEscape(value: String): String = value
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")
    .replace("\n", "\\n")
    .replace("\r", "\\r")

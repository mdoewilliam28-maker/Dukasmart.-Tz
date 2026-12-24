package tz.dukasmart.app

import android.os.Bundle
import org.json.JSONObject
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
 override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); val dao=StoreDatabase.get(this).dao(); setContent { DukaSmartApp(dao) } }
}
private enum class Tab(val label:String) { HOME("Home"), SALES("Sales"), STOCK("Stock"), MONEY("Money"), MORE("More") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun DukaSmartApp(dao:StoreDao) {
 var tab by remember { mutableStateOf(Tab.HOME) }
 var dialog by remember { mutableStateOf("") }
 var notice by remember { mutableStateOf("") }
 var showTranslator by remember { mutableStateOf(false) }
 val products by dao.products().collectAsStateWithLifecycle(emptyList())
 val sales by dao.sales().collectAsStateWithLifecycle(emptyList())
 val expenses by dao.expenses().collectAsStateWithLifecycle(emptyList())
 val incomes by dao.incomes().collectAsStateWithLifecycle(emptyList())
 val zone= remember { ZoneId.systemDefault() }
 val todayStart= remember { LocalDate.now().atStartOfDay(zone).toInstant().toEpochMilli() }
 val monthStart= remember { LocalDate.now().withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli() }
 val todaySales by dao.salesSince(todayStart).collectAsStateWithLifecycle(0L)
 val todayExpenses by dao.expensesSince(todayStart).collectAsStateWithLifecycle(0L)
 val todayIncome by dao.incomeSince(todayStart).collectAsStateWithLifecycle(0L)
 val monthSales by dao.salesSince(monthStart).collectAsStateWithLifecycle(0L)
 val monthExpenses by dao.expensesSince(monthStart).collectAsStateWithLifecycle(0L)
 val monthIncome by dao.incomeSince(monthStart).collectAsStateWithLifecycle(0L)
 val saleCount by dao.saleCountSince(monthStart).collectAsStateWithLifecycle(0)
 val lowStock by dao.lowStockCount().collectAsStateWithLifecycle(0)
 val scope= rememberCoroutineScope()
 val context= LocalContext.current

 val csvLauncher=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
  if(uri!=null) runCatching {
   val csv=buildString { appendLine("Date,Product,Quantity,Unit Price TZS,Total TZS"); sales.forEach { appendLine("\"${it.createdAt}\",\"${it.productName.replace("\"","") }\",${it.quantity},${it.unitPrice},${it.total}") } }
   context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(csv) } ?: error("Cannot write file")
  }.onSuccess { notice="Sales CSV exported." }.onFailure { notice="Export failed: ${it.localizedMessage}" }
 }
 val backupLauncher=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
  if(uri!=null) runCatching {
   val root=JSONObject().put("format","DukaSmartTZ-backup-v2").put("createdAt",System.currentTimeMillis())
   fun arr(values:List<JSONObject>)=org.json.JSONArray().also { a->values.forEach { a.put(it) } }
   root.put("products",arr(products.map { JSONObject().put("id",it.id).put("name",it.name).put("sku",it.sku).put("category",it.category).put("quantity",it.quantity).put("buyPrice",it.buyPrice).put("sellPrice",it.sellPrice) }))
   root.put("sales",arr(sales.map { JSONObject().put("id",it.id).put("productName",it.productName).put("quantity",it.quantity).put("unitPrice",it.unitPrice).put("total",it.total).put("createdAt",it.createdAt) }))
   root.put("customers",org.json.JSONArray())
   root.put("expenses",arr(expenses.map { JSONObject().put("id",it.id).put("title",it.title).put("amount",it.amount).put("createdAt",it.createdAt) }))
   root.put("incomes",arr(incomes.map { JSONObject().put("id",it.id).put("title",it.title).put("amount",it.amount).put("createdAt",it.createdAt) }))
   context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(root.toString()) } ?: error("Cannot write backup")
  }.onSuccess { notice="Backup exported successfully." }.onFailure { notice="Backup failed: ${it.localizedMessage}" }
 }
 val restoreLauncher=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
  if(uri!=null) runCatching {
   val raw=context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: error("Cannot open backup")
   val root=JSONObject(raw); require(root.optString("format").startsWith("DukaSmartTZ-backup-")) { "Unsupported backup" }
   fun <T> readArray(key:String, convert:(JSONObject)->T):List<T> {
    val a=root.optJSONArray(key) ?: org.json.JSONArray()
    return (0 until a.length()).map { convert(a.getJSONObject(it)) }
   }
   val p=readArray("products") { Product(it.optLong("id"),it.optString("name"),it.optString("sku"),it.optString("category","General"),it.optInt("quantity"),it.optLong("buyPrice"),it.optLong("sellPrice")) }
   val s=readArray("sales") { Sale(it.optLong("id"),it.optString("productName"),it.optInt("quantity"),it.optLong("unitPrice"),it.optLong("total"),it.optLong("createdAt")) }
   val c=readArray("customers") { Customer(it.optLong("id"),it.optString("name"),it.optString("phone"),it.optLong("balance")) }
   val e=readArray("expenses") { Expense(it.optLong("id"),it.optString("title"),it.optLong("amount"),it.optLong("createdAt")) }
   val i=readArray("incomes") { Income(it.optLong("id"),it.optString("title"),it.optLong("amount"),it.optLong("createdAt")) }
   scope.launch { dao.restoreBackup(p,s,c,e,i); notice="Backup restored." }
  }.onFailure { notice="Restore failed: ${it.localizedMessage}" }
 }

 MaterialTheme(colorScheme=lightColorScheme(primary=androidx.compose.ui.graphics.Color(0xFFB58B18),onPrimary=androidx.compose.ui.graphics.Color.White,secondary=androidx.compose.ui.graphics.Color(0xFFD4AF37),background=androidx.compose.ui.graphics.Color(0xFFF8F7F3),surface=androidx.compose.ui.graphics.Color.White,onSurface=androidx.compose.ui.graphics.Color(0xFF202124),surfaceVariant=androidx.compose.ui.graphics.Color(0xFFF0EEE7))) {
  Scaffold(
   containerColor=MaterialTheme.colorScheme.background,
   topBar={ TopAppBar(title={ Column { Text("DUKASMART TZ",fontWeight=FontWeight.Bold); Text("Business management • TZS",style=MaterialTheme.typography.labelSmall) } },colors=TopAppBarDefaults.topAppBarColors(containerColor=MaterialTheme.colorScheme.surface)) },
   bottomBar={ NavigationBar(containerColor=MaterialTheme.colorScheme.surface) { Tab.entries.forEach { t -> NavigationBarItem(selected=tab==t,onClick={tab=t},icon={ Icon(when(t){Tab.HOME->Icons.Default.Home;Tab.SALES->Icons.Default.PointOfSale;Tab.STOCK->Icons.Default.Inventory2;Tab.MONEY->Icons.Default.AccountBalanceWallet;Tab.MORE->Icons.Default.MoreHoriz},contentDescription=t.label) },label={Text(t.label)}) } } }
  ) { padding ->
   Column(Modifier.fillMaxSize().padding(padding).padding(horizontal=16.dp)) {
    if(notice.isNotBlank()) Card(Modifier.fillMaxWidth().padding(top=8.dp)) { Row(Modifier.padding(10.dp),verticalAlignment=Alignment.CenterVertically) { Text(notice,Modifier.weight(1f)); TextButton(onClick={notice=""}) { Text("Dismiss") } } }
    when(tab) {
     Tab.HOME -> HomeScreen(todaySales,todayExpenses,todayIncome,monthSales,monthExpenses,monthIncome,products.size,lowStock,saleCount)
     Tab.STOCK -> StockScreen(products,{dialog="product"},{p-> if(p.quantity>0) scope.launch { dao.completeSale(p,1); notice="Sale saved." } else notice="Out of stock." },{p->dialog="restock:${p.id}"})
     Tab.SALES -> SalesScreen(sales,products,{p->if(p.quantity>0) scope.launch { dao.completeSale(p,1); notice="Sale saved." } else notice="Out of stock."})
     Tab.MONEY -> MoneyScreen(incomes,expenses,todayIncome,todayExpenses,{dialog="income"},{dialog="expense"})
     Tab.MORE -> if(showTranslator) Column { TextButton(onClick={showTranslator=false}) { Text("← Back to tools") }; TranslatorScreen() } else MoreScreen({csvLauncher.launch("DukaSmart-sales.csv")},{backupLauncher.launch("DukaSmart-backup.json")},{restoreLauncher.launch(arrayOf("application/json","text/*"))},{tab=Tab.MONEY},{showTranslator=true})
    }
   }
  }
  when {
   dialog=="product" -> ProductDialog({dialog=""}) { p->scope.launch { dao.addProduct(p); notice="Product saved." }; dialog="" }
   dialog=="income" -> MoneyEntryDialog("Add money / income","Source or reason",{dialog=""}) { title,amount->scope.launch { dao.addIncome(Income(title=title,amount=amount)); notice="Money added to records." }; dialog="" }
   dialog=="expense" -> MoneyEntryDialog("Add expense","Expense description",{dialog=""}) { title,amount->scope.launch { dao.addExpense(Expense(title=title,amount=amount)); notice="Expense saved." }; dialog="" }
   dialog.startsWith("restock:") -> {
    val id=dialog.substringAfter(":").toLongOrNull()
    val product=products.firstOrNull { it.id==id }
    if(product!=null) RestockDialog(product,{dialog=""}) { amount->scope.launch { dao.addStock(product.id,product.quantity+amount); notice="Stock quantity updated." }; dialog="" }
   }
  }
 }
}

@Composable private fun HomeScreen(todaySales:Long,todayExpenses:Long,todayIncome:Long,monthSales:Long,monthExpenses:Long,monthIncome:Long,products:Int,lowStock:Int,saleCount:Int) {
 LazyColumn(contentPadding=PaddingValues(vertical=14.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
  item { Text("Business overview",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold) }
  item { Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) { MetricCard("Today's sales",money(todaySales),Modifier.weight(1f)); MetricCard("Today's expenses",money(todayExpenses),Modifier.weight(1f)) } }
  item { Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) { MetricCard("Money added",money(todayIncome),Modifier.weight(1f)); MetricCard("Net movement",money(todaySales+todayIncome-todayExpenses),Modifier.weight(1f)) } }
  item { Text("This month",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold) }
  item { Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) { MetricCard("Sales",money(monthSales),Modifier.weight(1f)); MetricCard("Expenses",money(monthExpenses),Modifier.weight(1f)) } }
  item { Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) { MetricCard("Other money in",money(monthIncome),Modifier.weight(1f)); MetricCard("Net movement",money(monthSales+monthIncome-monthExpenses),Modifier.weight(1f)) } }
  item { Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) { MetricCard("Products",products.toString(),Modifier.weight(1f)); MetricCard("Sales count",saleCount.toString(),Modifier.weight(1f)) } }
  item { Card { Row(Modifier.fillMaxWidth().padding(16.dp),verticalAlignment=Alignment.CenterVertically) { Icon(Icons.Default.WarningAmber,null,tint=MaterialTheme.colorScheme.primary); Spacer(Modifier.width(10.dp)); Text("Low-stock products: $lowStock",fontWeight=FontWeight.SemiBold) } } }
  item { Text("Net movement is recorded sales + other money added − recorded expenses. It is not a bank reconciliation or audited profit.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }
 }
}
@Composable private fun MetricCard(label:String,value:String,modifier:Modifier=Modifier) { Card(modifier,shape=RoundedCornerShape(16.dp)) { Column(Modifier.padding(14.dp)) { Text(label,style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant); Spacer(Modifier.height(8.dp)); Text(value,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold,color=MaterialTheme.colorScheme.primary) } } }

@Composable private fun StockScreen(products:List<Product>,onAdd:()->Unit,onSell:(Product)->Unit,onRestock:(Product)->Unit) {
 Column(Modifier.fillMaxSize()) {
  Row(Modifier.fillMaxWidth().padding(vertical=12.dp),verticalAlignment=Alignment.CenterVertically) { Text("Inventory",Modifier.weight(1f),style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold); Button(onClick=onAdd) { Icon(Icons.Default.Add,null); Text("Add product") } }
  if(products.isEmpty()) EmptyState("No products yet","Add a product to start tracking stock.")
  else LazyColumn(verticalArrangement=Arrangement.spacedBy(8.dp),contentPadding=PaddingValues(bottom=12.dp)) { items(products,key={it.id}) { p-> Card { Column(Modifier.fillMaxWidth().padding(12.dp)) { Text(p.name,fontWeight=FontWeight.Bold); Text("${p.category} • Stock: ${p.quantity} • ${money(p.sellPrice)}",style=MaterialTheme.typography.bodySmall); Row { TextButton(onClick={onSell(p)},enabled=p.quantity>0) { Text("Sell 1") }; TextButton(onClick={onRestock(p)}) { Text("Add stock") } } } } } }
 }
}
@Composable private fun SalesScreen(sales:List<Sale>,products:List<Product>,onSell:(Product)->Unit) {
 Column(Modifier.fillMaxSize()) {
  Text("Sales & checkout",Modifier.padding(top=14.dp,bottom=6.dp),style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
  Text("Choose a product to record a one-unit sale.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
  LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp),contentPadding=PaddingValues(vertical=10.dp)) {
   item { Text("Products",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold) }
   items(products,key={"p${it.id}"}) { p->SimpleRow(p.name,"Stock ${p.quantity} • ${money(p.sellPrice)}",action={TextButton(onClick={onSell(p)},enabled=p.quantity>0){Text("Sell")}}) }
   item { Text("Recent sales",Modifier.padding(top=12.dp),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold) }
   if(sales.isEmpty()) item { Text("No sales recorded yet.") }
   items(sales,key={"s${it.id}"}) { s->SimpleRow(s.productName,"${s.quantity} × ${money(s.unitPrice)} • ${dateTime(s.createdAt)}",money(s.total)) }
  }
 }
}
@Composable private fun MoneyScreen(incomes:List<Income>,expenses:List<Expense>,incomeToday:Long,expenseToday:Long,onIncome:()->Unit,onExpense:()->Unit) {
 Column(Modifier.fillMaxSize()) {
  Text("Money management",Modifier.padding(top=14.dp,bottom=10.dp),style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
  Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { Button(onClick=onIncome,modifier=Modifier.weight(1f)) { Icon(Icons.Default.Add,null); Text("Add money") }; OutlinedButton(onClick=onExpense,modifier=Modifier.weight(1f)) { Icon(Icons.Default.Remove,null); Text("Add expense") } }
  Row(horizontalArrangement=Arrangement.spacedBy(8.dp),modifier=Modifier.padding(vertical=10.dp)) { MetricCard("Today in",money(incomeToday),Modifier.weight(1f)); MetricCard("Today out",money(expenseToday),Modifier.weight(1f)) }
  LazyColumn(verticalArrangement=Arrangement.spacedBy(8.dp),contentPadding=PaddingValues(bottom=12.dp)) {
   item { Text("Money added",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold) }
   if(incomes.isEmpty()) item { Text("No additional money recorded.") }
   items(incomes,key={"i${it.id}"}) { SimpleRow(it.title,dateTime(it.createdAt),"+ ${money(it.amount)}") }
   item { Text("Expenses",Modifier.padding(top=12.dp),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold) }
   if(expenses.isEmpty()) item { Text("No expenses recorded.") }
   items(expenses,key={"e${it.id}"}) { SimpleRow(it.title,dateTime(it.createdAt),"- ${money(it.amount)}") }
  }
 }
}
@Composable private fun MoreScreen(onCsv:()->Unit,onBackup:()->Unit,onRestore:()->Unit,onMoney:()->Unit,onTranslate:()->Unit) {
 Column(Modifier.fillMaxSize()) {
  Text("Tools & settings",Modifier.padding(top=14.dp,bottom=12.dp),style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
  OutlinedButton(onClick=onMoney,modifier=Modifier.fillMaxWidth()) { Icon(Icons.Default.AccountBalanceWallet,null); Text("Money, income & expenses") }
  OutlinedButton(onClick=onTranslate,modifier=Modifier.fillMaxWidth()) { Icon(Icons.Default.Translate,null); Text("English ↔ Swahili translator") }
  OutlinedButton(onClick=onCsv,modifier=Modifier.fillMaxWidth()) { Icon(Icons.Default.FileDownload,null); Text("Export sales CSV") }
  OutlinedButton(onClick=onBackup,modifier=Modifier.fillMaxWidth()) { Icon(Icons.Default.Backup,null); Text("Create backup") }
  OutlinedButton(onClick=onRestore,modifier=Modifier.fillMaxWidth()) { Icon(Icons.Default.Restore,null); Text("Restore backup") }
  Spacer(Modifier.height(12.dp))
  Text("DukaSmart TZ • 1.1.0",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
  Text("Offline-first. Your business records stay on this device.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
 }
}
@Composable private fun TranslatorScreen() {
 val phrases= remember { mapOf("hello" to "habari","good morning" to "habari za asubuhi","good afternoon" to "habari za mchana","good evening" to "habari za jioni","thank you" to "asante","thank you very much" to "asante sana","please" to "tafadhali","sorry" to "samahani","how are you" to "habari yako","i am fine" to "nzuri","goodbye" to "kwa heri","welcome" to "karibu","yes" to "ndiyo","no" to "hapana","water" to "maji","food" to "chakula","money" to "pesa","shop" to "duka","how much is this" to "hii ni bei gani","i need help" to "ninahitaji msaada","where is the market" to "soko liko wapi","see you tomorrow" to "tutaonana kesho","my name is" to "jina langu ni") }
 var source by remember { mutableStateOf("") }
 var reverse by remember { mutableStateOf(false) }
 val result= remember(source,reverse) {
  val input=source.trim().lowercase()
  if(input.isBlank()) "" else if(!reverse) phrases[input] ?: "Phrase not available in the offline dictionary yet." else phrases.entries.firstOrNull { it.value==input }?.key ?: "Tafsiri haipatikani kwenye kamusi ya nje ya mtandao."
 }
 Column(Modifier.fillMaxSize().padding(top=14.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
  Row(verticalAlignment=Alignment.CenterVertically) { Text("Translator",Modifier.weight(1f),style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold); TextButton(onClick={reverse=!reverse;source=""}) { Text(if(reverse) "Swahili → English" else "English → Swahili") } }
  Text(if(reverse) "Kiswahili" else "English",style=MaterialTheme.typography.labelLarge)
  OutlinedTextField(source,{source=it},modifier=Modifier.fillMaxWidth(),label={Text("Enter a word or short phrase")},minLines=3)
  Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) { Text("Translation",fontWeight=FontWeight.Bold,color=MaterialTheme.colorScheme.primary); Spacer(Modifier.height(8.dp)); Text(result.ifBlank { "Your translation will appear here." }) } }
  Text("This is a small offline phrase dictionary, not a full machine translator. More phrases can be added in future updates.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
 }
}
@Composable private fun SimpleRow(title:String,subtitle:String,trailing:String?=null,action:(@Composable ()->Unit)?=null) { Card { Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(title,fontWeight=FontWeight.SemiBold); Text(subtitle,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }; if(trailing!=null) Text(trailing,fontWeight=FontWeight.Bold,color=MaterialTheme.colorScheme.primary); action?.invoke() } } }
@Composable private fun EmptyState(title:String,description:String) { Column(Modifier.fillMaxWidth().padding(24.dp),horizontalAlignment=Alignment.CenterHorizontally) { Icon(Icons.Default.Inventory2,null,tint=MaterialTheme.colorScheme.primary,modifier=Modifier.size(40.dp)); Text(title,fontWeight=FontWeight.Bold); Text(description,style=MaterialTheme.typography.bodySmall) } }
@Composable private fun ProductDialog(onDismiss:()->Unit,onSave:(Product)->Unit) {
 var name by remember{mutableStateOf("")}; var sku by remember{mutableStateOf("")}; var category by remember{mutableStateOf("General")}; var qty by remember{mutableStateOf("1")}; var buy by remember{mutableStateOf("")}; var sell by remember{mutableStateOf("")}
 AlertDialog(onDismissRequest=onDismiss,title={Text("Add product")},text={Column(verticalArrangement=Arrangement.spacedBy(6.dp)) {
  OutlinedTextField(name,{name=it},label={Text("Product name *")},singleLine=true)
  OutlinedTextField(sku,{sku=it},label={Text("Product code (optional)")},singleLine=true)
  OutlinedTextField(category,{category=it},label={Text("Category")},singleLine=true)
  OutlinedTextField(qty,{qty=it},label={Text("Opening stock")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),singleLine=true)
  OutlinedTextField(buy,{buy=it},label={Text("Buying price (TZS)")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),singleLine=true)
  OutlinedTextField(sell,{sell=it},label={Text("Selling price (TZS)")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),singleLine=true)
 }},confirmButton={TextButton(enabled=name.isNotBlank()&&(qty.toIntOrNull()?:-1)>=0&&(buy.toLongOrNull()?:-1)>=0&&(sell.toLongOrNull()?:0)>0,onClick={onSave(Product(name=name.trim(),sku=sku.trim(),category=category.trim().ifBlank{"General"},quantity=qty.toInt(),buyPrice=buy.toLong(),sellPrice=sell.toLong()))}){Text("Save")}},dismissButton={TextButton(onClick=onDismiss){Text("Cancel")}})
}
@Composable private fun MoneyEntryDialog(title:String,descriptionLabel:String,onDismiss:()->Unit,onSave:(String,Long)->Unit) {
 var description by remember{mutableStateOf("")}; var amount by remember{mutableStateOf("")}
 AlertDialog(onDismissRequest=onDismiss,title={Text(title)},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
  OutlinedTextField(description,{description=it},label={Text(descriptionLabel)},singleLine=true)
  OutlinedTextField(amount,{amount=it},label={Text("Amount (TZS)")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),singleLine=true)
 }},confirmButton={TextButton(enabled=description.isNotBlank()&&(amount.toLongOrNull()?:0)>0,onClick={onSave(description.trim(),amount.toLong())}){Text("Save record")}},dismissButton={TextButton(onClick=onDismiss){Text("Cancel")}})
}
@Composable private fun RestockDialog(product:Product,onDismiss:()->Unit,onAdd:(Int)->Unit) {
 var count by remember{mutableStateOf("")}
 AlertDialog(onDismissRequest=onDismiss,title={Text("Add stock: ${product.name}")},text={OutlinedTextField(count,{count=it},label={Text("Quantity to add")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))},confirmButton={TextButton(enabled=(count.toIntOrNull()?:0)>0,onClick={onAdd(count.toInt())}){Text("Add stock")}},dismissButton={TextButton(onClick=onDismiss){Text("Cancel")}})
}
private fun money(value:Long)="TZS "+NumberFormat.getNumberInstance(Locale("en","TZ")).format(value)
private fun dateTime(value:Long)=SimpleDateFormat("dd MMM, HH:mm",Locale.getDefault()).format(Date(value))

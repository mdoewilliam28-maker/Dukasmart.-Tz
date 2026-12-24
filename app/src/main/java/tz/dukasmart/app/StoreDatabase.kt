package tz.dukasmart.app

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "products")
data class Product(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val sku: String = "", val category: String = "General", val quantity: Int, val buyPrice: Long, val sellPrice: Long)
@Entity(tableName = "sales")
data class Sale(@PrimaryKey(autoGenerate = true) val id: Long = 0, val productName: String, val quantity: Int, val unitPrice: Long, val total: Long, val createdAt: Long = System.currentTimeMillis())
@Entity(tableName = "customers")
data class Customer(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val phone: String = "", val balance: Long = 0)
@Entity(tableName = "expenses")
data class Expense(@PrimaryKey(autoGenerate = true) val id: Long = 0, val title: String, val amount: Long, val createdAt: Long = System.currentTimeMillis())
@Entity(tableName = "incomes")
data class Income(@PrimaryKey(autoGenerate = true) val id: Long = 0, val title: String, val amount: Long, val createdAt: Long = System.currentTimeMillis())

@Dao
interface StoreDao {
 @Query("SELECT * FROM products ORDER BY name") fun products(): Flow<List<Product>>
 @Query("SELECT * FROM sales ORDER BY createdAt DESC LIMIT 200") fun sales(): Flow<List<Sale>>
 @Query("SELECT * FROM customers ORDER BY name") fun customers(): Flow<List<Customer>>
 @Query("SELECT * FROM expenses ORDER BY createdAt DESC LIMIT 200") fun expenses(): Flow<List<Expense>>
 @Query("SELECT * FROM incomes ORDER BY createdAt DESC LIMIT 200") fun incomes(): Flow<List<Income>>
 @Query("SELECT COALESCE(SUM(total),0) FROM sales WHERE createdAt >= :start") fun salesSince(start: Long): Flow<Long>
 @Query("SELECT COALESCE(SUM(amount),0) FROM expenses WHERE createdAt >= :start") fun expensesSince(start: Long): Flow<Long>
 @Query("SELECT COALESCE(SUM(amount),0) FROM incomes WHERE createdAt >= :start") fun incomeSince(start: Long): Flow<Long>
 @Query("SELECT COUNT(*) FROM products WHERE quantity <= 5") fun lowStockCount(): Flow<Int>
 @Query("SELECT COUNT(*) FROM sales WHERE createdAt >= :start") fun saleCountSince(start: Long): Flow<Int>
 @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun addProduct(product: Product)
 @Insert suspend fun addExpense(expense: Expense)
 @Insert suspend fun addIncome(income: Income)
 @Insert suspend fun addCustomer(customer: Customer)
 @Insert suspend fun addSale(sale: Sale)
 @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putProducts(items: List<Product>)
 @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSales(items: List<Sale>)
 @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putCustomers(items: List<Customer>)
 @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putExpenses(items: List<Expense>)
 @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putIncomes(items: List<Income>)
 @Query("DELETE FROM products") suspend fun clearProducts()
 @Query("DELETE FROM sales") suspend fun clearSales()
 @Query("DELETE FROM customers") suspend fun clearCustomers()
 @Query("DELETE FROM expenses") suspend fun clearExpenses()
 @Query("DELETE FROM incomes") suspend fun clearIncomes()
 @Transaction suspend fun restoreBackup(products: List<Product>, sales: List<Sale>, customers: List<Customer>, expenses: List<Expense>, incomes: List<Income>) {
  clearProducts(); clearSales(); clearCustomers(); clearExpenses(); clearIncomes()
  if(products.isNotEmpty()) putProducts(products)
  if(sales.isNotEmpty()) putSales(sales)
  if(customers.isNotEmpty()) putCustomers(customers)
  if(expenses.isNotEmpty()) putExpenses(expenses)
  if(incomes.isNotEmpty()) putIncomes(incomes)
 }
 @Query("UPDATE products SET quantity = :quantity WHERE id = :id") suspend fun updateQuantity(id: Long, quantity: Int)
 @Query("UPDATE products SET quantity = :quantity WHERE id = :id") suspend fun addStock(id: Long, quantity: Int)
 @Transaction suspend fun completeSale(product: Product, count: Int) {
  require(count > 0 && product.quantity >= count)
  addSale(Sale(productName = product.name, quantity = count, unitPrice = product.sellPrice, total = product.sellPrice * count))
  updateQuantity(product.id, product.quantity - count)
 }
}

@Database(entities = [Product::class, Sale::class, Customer::class, Expense::class, Income::class], version = 2, exportSchema = false)
abstract class StoreDatabase : RoomDatabase() {
 abstract fun dao(): StoreDao
 companion object {
  private val MIGRATION_1_2 = object : Migration(1,2) {
   override fun migrate(db: SupportSQLiteDatabase) {
    db.execSQL("CREATE TABLE IF NOT EXISTS incomes (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL, amount INTEGER NOT NULL, createdAt INTEGER NOT NULL)")
   }
  }
  @Volatile private var INSTANCE: StoreDatabase? = null
  fun get(context: Context): StoreDatabase = INSTANCE ?: synchronized(this) {
   INSTANCE ?: Room.databaseBuilder(context.applicationContext, StoreDatabase::class.java, "dukasmart-local.db")
    .addMigrations(MIGRATION_1_2).build().also { INSTANCE = it }
  }
 }
}

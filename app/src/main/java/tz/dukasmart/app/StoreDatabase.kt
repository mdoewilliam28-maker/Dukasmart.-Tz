package tz.dukasmart.app

import android.content.Context
import androidx.room.Database
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "products")
data class Product(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val sku: String = "",
    val category: String = "General",
    val quantity: Int,
    val buyPrice: Long,
    val sellPrice: Long
)

@Entity(tableName = "sales")
data class Sale(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val productName: String,
    val quantity: Int,
    val unitPrice: Long,
    val total: Long,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "customers")
data class Customer(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val phone: String = "",
    val balance: Long = 0
)

@Entity(tableName = "expenses")
data class Expense(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val amount: Long,
    val createdAt: Long = System.currentTimeMillis()
)

@Dao
interface StoreDao {
    @Query("SELECT * FROM products ORDER BY name") fun products(): Flow<List<Product>>
    @Query("SELECT * FROM sales ORDER BY createdAt DESC LIMIT 100") fun sales(): Flow<List<Sale>>
    @Query("SELECT * FROM customers ORDER BY name") fun customers(): Flow<List<Customer>>
    @Query("SELECT * FROM expenses ORDER BY createdAt DESC LIMIT 100") fun expenses(): Flow<List<Expense>>
    @Query("SELECT COALESCE(SUM(total), 0) FROM sales WHERE createdAt >= :start") fun salesSince(start: Long): Flow<Long>
    @Query("SELECT COALESCE(SUM(amount), 0) FROM expenses WHERE createdAt >= :start") fun expensesSince(start: Long): Flow<Long>
    @Query("SELECT COUNT(*) FROM products WHERE quantity <= 5") fun lowStockCount(): Flow<Int>
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun addProduct(product: Product)
    @Insert suspend fun addExpense(expense: Expense)
    @Insert suspend fun addCustomer(customer: Customer)
    @Insert suspend fun addSale(sale: Sale)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putProducts(items: List<Product>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSales(items: List<Sale>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putCustomers(items: List<Customer>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putExpenses(items: List<Expense>)
    @Query("DELETE FROM products") suspend fun clearProducts()
    @Query("DELETE FROM sales") suspend fun clearSales()
    @Query("DELETE FROM customers") suspend fun clearCustomers()
    @Query("DELETE FROM expenses") suspend fun clearExpenses()
    @Transaction
    suspend fun restoreBackup(products: List<Product>, sales: List<Sale>, customers: List<Customer>, expenses: List<Expense>) {
        clearProducts(); clearSales(); clearCustomers(); clearExpenses()
        putProducts(products); putSales(sales); putCustomers(customers); putExpenses(expenses)
    }
    @Query("UPDATE products SET quantity = :quantity WHERE id = :id") suspend fun updateQuantity(id: Long, quantity: Int)
    @Query("UPDATE customers SET balance = balance + :amount WHERE id = :id") suspend fun addCustomerDebt(id: Long, amount: Long)
    @Query("UPDATE customers SET balance = CASE WHEN balance > :amount THEN balance - :amount ELSE 0 END WHERE id = :id") suspend fun recordCustomerPayment(id: Long, amount: Long)
    @Transaction
    suspend fun completeSale(product: Product, count: Int) {
        require(count > 0 && product.quantity >= count)
        addSale(Sale(productName = product.name, quantity = count, unitPrice = product.sellPrice, total = product.sellPrice * count))
        updateQuantity(product.id, product.quantity - count)
    }
}

@Database(entities = [Product::class, Sale::class, Customer::class, Expense::class], version = 1, exportSchema = false)
abstract class StoreDatabase : RoomDatabase() {
    abstract fun dao(): StoreDao
    companion object {
        @Volatile private var INSTANCE: StoreDatabase? = null
        fun get(context: Context): StoreDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(context.applicationContext, StoreDatabase::class.java, "dukasmart-local.db").build().also { INSTANCE = it }
        }
    }
}

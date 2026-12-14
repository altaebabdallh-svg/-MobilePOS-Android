package com.mobilepos.app

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import java.io.FileInputStream
import java.io.FileOutputStream
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import java.security.SecureRandom
import android.util.Base64

data class Product(val id: Long, val name: String, val code: String, val category: String, val buy: Double, val sell: Double, val qty: Int)
data class Invoice(val id: Long, val date: String, val total: Double, val count: Int, val customer: String = "", val paymentType: String = "نقدي", val paid: Double = 0.0)
data class Supplier(val id: Long, val name: String, val phone: String, val address: String)
data class Purchase(val id: Long, val supplier: String, val date: String, val total: Double)
data class Customer(val id: Long, val name: String, val phone: String, val address: String, val balance: Double)
data class CustomerPayment(val id: Long, val date: String, val amount: Double, val note: String)
data class Expense(val id: Long, val title: String, val category: String, val amount: Double, val date: String, val note: String)
data class PosUser(val id:Long,val username:String,val displayName:String,val role:String,val active:Boolean)
data class AuditEntry(val id:Long,val createdAt:String,val username:String,val action:String,val details:String)
data class PosReport(val sales: Double, val cost: Double, val grossProfit: Double, val expenses: Double, val netProfit: Double, val purchases: Double, val debts: Double, val invoiceCount: Int)

class PosDatabase(context: Context) : SQLiteOpenHelper(context, "mobile_pos.db", null, 5) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE products(id INTEGER PRIMARY KEY AUTOINCREMENT,name TEXT NOT NULL,code TEXT,category TEXT,buy REAL NOT NULL,sell REAL NOT NULL,qty INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE invoices(id INTEGER PRIMARY KEY AUTOINCREMENT,created_at TEXT NOT NULL,total REAL NOT NULL,item_count INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE invoice_items(id INTEGER PRIMARY KEY AUTOINCREMENT,invoice_id INTEGER NOT NULL,product_id INTEGER NOT NULL,product_name TEXT NOT NULL,qty INTEGER NOT NULL,unit_price REAL NOT NULL,line_total REAL NOT NULL)")
        createPurchaseTables(db)
        createCustomerTables(db)
        createReportingTables(db)
        createSecurityTables(db)
    }
    private fun createPurchaseTables(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS suppliers(id INTEGER PRIMARY KEY AUTOINCREMENT,name TEXT NOT NULL,phone TEXT,address TEXT)")
        db.execSQL("CREATE TABLE IF NOT EXISTS purchases(id INTEGER PRIMARY KEY AUTOINCREMENT,supplier_name TEXT NOT NULL,created_at TEXT NOT NULL,total REAL NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS purchase_items(id INTEGER PRIMARY KEY AUTOINCREMENT,purchase_id INTEGER NOT NULL,product_id INTEGER NOT NULL,product_name TEXT NOT NULL,qty INTEGER NOT NULL,unit_cost REAL NOT NULL,line_total REAL NOT NULL)")
    }
    private fun createCustomerTables(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS customers(id INTEGER PRIMARY KEY AUTOINCREMENT,name TEXT NOT NULL,phone TEXT,address TEXT)")
        db.execSQL("CREATE TABLE IF NOT EXISTS customer_payments(id INTEGER PRIMARY KEY AUTOINCREMENT,customer_id INTEGER NOT NULL,invoice_id INTEGER,created_at TEXT NOT NULL,amount REAL NOT NULL,note TEXT)")
        db.execSQL("ALTER TABLE invoices ADD COLUMN customer_id INTEGER")
        db.execSQL("ALTER TABLE invoices ADD COLUMN payment_type TEXT NOT NULL DEFAULT 'نقدي'")
        db.execSQL("ALTER TABLE invoices ADD COLUMN paid_amount REAL NOT NULL DEFAULT 0")
    }
    private fun createReportingTables(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS expenses(id INTEGER PRIMARY KEY AUTOINCREMENT,title TEXT NOT NULL,category TEXT NOT NULL,amount REAL NOT NULL,created_at TEXT NOT NULL,note TEXT)")
        db.execSQL("ALTER TABLE invoice_items ADD COLUMN unit_cost REAL NOT NULL DEFAULT 0")
        db.execSQL("UPDATE invoice_items SET unit_cost=COALESCE((SELECT buy FROM products WHERE products.id=invoice_items.product_id),0) WHERE unit_cost=0")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createPurchaseTables(db)
        if (oldVersion < 3) createCustomerTables(db)
        if (oldVersion < 4) createReportingTables(db)
        if (oldVersion < 5) createSecurityTables(db)
    }
    @Volatile private var activeUsername: String = "النظام"
    private fun createSecurityTables(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS users(id INTEGER PRIMARY KEY AUTOINCREMENT,username TEXT NOT NULL UNIQUE,display_name TEXT NOT NULL,role TEXT NOT NULL CHECK(role IN ('ADMIN','CASHIER')),salt TEXT NOT NULL,password_hash TEXT NOT NULL,active INTEGER NOT NULL DEFAULT 1,created_at TEXT NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS audit_log(id INTEGER PRIMARY KEY AUTOINCREMENT,created_at TEXT NOT NULL,username TEXT NOT NULL,action TEXT NOT NULL,details TEXT NOT NULL)")
        val c=db.rawQuery("SELECT COUNT(*) FROM users",null); val empty=try{c.moveToFirst() && c.getInt(0)==0}finally{c.close()}
        if(empty){ val salt=randomSalt(); val v=ContentValues().apply{put("username","admin");put("display_name","مدير النظام");put("role","ADMIN");put("salt",salt);put("password_hash",hashPassword("12345678",salt));put("active",1);put("created_at",now())};db.insertOrThrow("users",null,v) }
    }
    private fun randomSalt():String { val bytes=ByteArray(16);SecureRandom().nextBytes(bytes);return Base64.encodeToString(bytes,Base64.NO_WRAP) }
    private fun hashPassword(password:String,salt:String):String { val spec=PBEKeySpec(password.toCharArray(),Base64.decode(salt,Base64.NO_WRAP),120000,256);return try{Base64.encodeToString(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded,Base64.NO_WRAP)}finally{spec.clearPassword()} }
    fun login(username:String,password:String):PosUser? {
        var result:PosUser?=null
        readableDatabase.rawQuery("SELECT id,username,display_name,role,salt,password_hash,active FROM users WHERE username=? COLLATE NOCASE",arrayOf(username.trim())).use{c->if(c.moveToFirst()&&c.getInt(6)==1&&hashPassword(password,c.getString(4))==c.getString(5)) result=PosUser(c.getLong(0),c.getString(1),c.getString(2),c.getString(3),true)}
        if(result!=null){activeUsername=result!!.username;log("تسجيل دخول","نجاح")};return result
    }
    fun logout(){log("تسجيل خروج","");activeUsername="النظام"}
    fun setActor(user:PosUser){activeUsername=user.username}
    private fun log(action:String,details:String){val v=ContentValues().apply{put("created_at",now());put("username",activeUsername);put("action",action);put("details",details)};writableDatabase.insert("audit_log",null,v)}
    fun createUser(username:String,displayName:String,password:String,role:String){require(username.matches(Regex("[A-Za-z0-9_.-]{3,30}"))){"اسم المستخدم يجب أن يكون 3 أحرف على الأقل وبالإنجليزية"};require(displayName.isNotBlank());require(password.length>=8){"كلمة المرور 8 أحرف على الأقل"};require(role=="ADMIN"||role=="CASHIER");val salt=randomSalt();val v=ContentValues().apply{put("username",username.trim());put("display_name",displayName.trim());put("role",role);put("salt",salt);put("password_hash",hashPassword(password,salt));put("active",1);put("created_at",now())};writableDatabase.insertOrThrow("users",null,v);log("إضافة موظف","$username / $role")}
    fun changePassword(userId:Long,current:String,newPassword:String){require(newPassword.length>=8){"كلمة المرور الجديدة يجب ألا تقل عن 8 أحرف"};val c=readableDatabase.rawQuery("SELECT salt,password_hash FROM users WHERE id=?",arrayOf(userId.toString()));val salt:String;val oldHash:String;try{require(c.moveToFirst()){"المستخدم غير موجود"};salt=c.getString(0);oldHash=c.getString(1)}finally{c.close()};require(hashPassword(current,salt)==oldHash){"كلمة المرور الحالية غير صحيحة"};val newSalt=randomSalt();val v=ContentValues().apply{put("salt",newSalt);put("password_hash",hashPassword(newPassword,newSalt))};writableDatabase.update("users",v,"id=?",arrayOf(userId.toString()));log("تغيير كلمة المرور","المستخدم $userId")}
    fun users():List<PosUser>{val out=mutableListOf<PosUser>();readableDatabase.rawQuery("SELECT id,username,display_name,role,active FROM users ORDER BY id",null).use{c->while(c.moveToNext())out.add(PosUser(c.getLong(0),c.getString(1),c.getString(2),c.getString(3),c.getInt(4)==1))};return out}
    fun updateUser(id:Long,displayName:String,role:String){require(displayName.isNotBlank()){"أدخل اسم الموظف"};require(role=="ADMIN"||role=="CASHIER");writableDatabase.execSQL("UPDATE users SET display_name=?,role=? WHERE id=?",arrayOf(displayName.trim(),role,id));log("تعديل بيانات موظف","ID=$id / $displayName / $role")}
    fun setUserActive(id:Long,active:Boolean){require(!(users().firstOrNull{it.id==id}?.username=="admin"&&!active)){"لا يمكن إيقاف حساب المدير الأساسي"};val v=ContentValues().apply{put("active",if(active)1 else 0)};writableDatabase.update("users",v,"id=?",arrayOf(id.toString()));log(if(active)"تفعيل موظف" else "إيقاف موظف","ID=$id")}
    fun auditLogs():List<AuditEntry>{val out=mutableListOf<AuditEntry>();readableDatabase.rawQuery("SELECT id,created_at,username,action,details FROM audit_log ORDER BY id DESC LIMIT 300",null).use{c->while(c.moveToNext())out.add(AuditEntry(c.getLong(0),c.getString(1),c.getString(2),c.getString(3),c.getString(4)))};return out}
    fun products(): List<Product> {
        val out=mutableListOf<Product>(); readableDatabase.rawQuery("SELECT * FROM products ORDER BY name",null).use { c -> while(c.moveToNext()) out.add(Product(c.getLong(0),c.getString(1),c.getString(2) ?: "",c.getString(3) ?: "",c.getDouble(4),c.getDouble(5),c.getInt(6))) }; return out
    }
    fun addProduct(name:String, code:String, category:String, buy:Double, sell:Double, qty:Int) { val v=ContentValues().apply { put("name",name);put("code",code);put("category",category);put("buy",buy);put("sell",sell);put("qty",qty) }; writableDatabase.insert("products",null,v);log("إضافة منتج",name) }
    fun sell(cart: Map<Long,Int>, customerId:Long?, paidAmount:Double): Long {
        val db=writableDatabase; db.beginTransaction()
        try {
            val all=products().associateBy { it.id }; var total=0.0; var count=0
            cart.forEach { (id,n) -> val p=all[id] ?: error("المنتج غير موجود"); require(n>0 && p.qty>=n) { "الكمية غير متوفرة: ${p.name}" }; total+=p.sell*n;count+=n }
            require(paidAmount >= 0 && paidAmount <= total) { "المبلغ المدفوع غير صحيح" }
            require(paidAmount == total || customerId != null) { "اختر عميلاً للبيع الآجل" }
            val date=now(); val type=if(paidAmount>=total) "نقدي" else "آجل"
            val iv=ContentValues().apply { put("created_at",date);put("total",total);put("item_count",count); if(customerId!=null) put("customer_id",customerId);put("payment_type",type);put("paid_amount",paidAmount) }
            val invoiceId=db.insertOrThrow("invoices",null,iv)
            cart.forEach { (id,n) -> val p=all[id]!!; val item=ContentValues().apply { put("invoice_id",invoiceId);put("product_id",id);put("product_name",p.name);put("qty",n);put("unit_price",p.sell);put("unit_cost",p.buy);put("line_total",p.sell*n) }; db.insertOrThrow("invoice_items",null,item); db.execSQL("UPDATE products SET qty=qty-? WHERE id=?",arrayOf(n,id)) }
            if(paidAmount>0 && customerId!=null) { val v=ContentValues().apply { put("customer_id",customerId);put("invoice_id",invoiceId);put("created_at",date);put("amount",paidAmount);put("note","دفعة عند إنشاء الفاتورة") };db.insertOrThrow("customer_payments",null,v) }
            log("إنشاء فاتورة","فاتورة $invoiceId / إجمالي $total"); db.setTransactionSuccessful(); return invoiceId
        } finally { db.endTransaction() }
    }
    fun invoices(): List<Invoice> { val out= mutableListOf<Invoice>(); readableDatabase.rawQuery("SELECT i.id,i.created_at,i.total,i.item_count,COALESCE(c.name,''),i.payment_type,i.paid_amount FROM invoices i LEFT JOIN customers c ON c.id=i.customer_id ORDER BY i.id DESC",null).use { c -> while(c.moveToNext()) out.add(Invoice(c.getLong(0),c.getString(1),c.getDouble(2),c.getInt(3),c.getString(4),c.getString(5),c.getDouble(6))) }; return out }
    fun invoiceText(id:Long):String { val b=StringBuilder("MOBILE POS\nفاتورة رقم: $id\n"); readableDatabase.rawQuery("SELECT i.created_at,i.total,i.payment_type,i.paid_amount,COALESCE(c.name,'') FROM invoices i LEFT JOIN customers c ON c.id=i.customer_id WHERE i.id=?",arrayOf(id.toString())).use { c -> if(c.moveToFirst()) b.append(c.getString(0)).append("\nالعميل: ").append(c.getString(4)).append("\nطريقة الدفع: ").append(c.getString(2)).append("\nالإجمالي: ").append(c.getDouble(1)).append("\nالمدفوع: ").append(c.getDouble(3)).append("\nالمتبقي: ").append(c.getDouble(1)-c.getDouble(3)).append(" ج.س\n") }; readableDatabase.rawQuery("SELECT product_name,qty,unit_price,line_total FROM invoice_items WHERE invoice_id=?",arrayOf(id.toString())).use { c -> while(c.moveToNext()) b.append(c.getString(0)).append(" x").append(c.getInt(1)).append("\n").append(c.getDouble(2)).append(" = ").append(c.getDouble(3)).append("\n") }; return b.append("\nشكراً لزيارتكم\n\n\n").toString() }
    fun addSupplier(name:String, phone:String, address:String) { val v=ContentValues().apply { put("name",name);put("phone",phone);put("address",address) }; writableDatabase.insert("suppliers",null,v);log("إضافة مورد",name) }
    fun suppliers():List<Supplier> { val out=mutableListOf<Supplier>(); readableDatabase.rawQuery("SELECT id,name,phone,address FROM suppliers ORDER BY name",null).use { c -> while(c.moveToNext()) out.add(Supplier(c.getLong(0),c.getString(1),c.getString(2)?:"",c.getString(3)?:"")) }; return out }
    fun addPurchase(productId:Long, supplier:String, qty:Int, unitCost:Double):Long { require(supplier.isNotBlank());require(qty>0);require(unitCost>=0); val db=writableDatabase;db.beginTransaction();try { val p=products().firstOrNull{it.id==productId}?:error("المنتج غير موجود");val total=qty*unitCost;val head=ContentValues().apply{put("supplier_name",supplier);put("created_at",now());put("total",total)};val id=db.insertOrThrow("purchases",null,head);val line=ContentValues().apply{put("purchase_id",id);put("product_id",p.id);put("product_name",p.name);put("qty",qty);put("unit_cost",unitCost);put("line_total",total)};db.insertOrThrow("purchase_items",null,line);db.execSQL("UPDATE products SET qty=qty+?,buy=? WHERE id=?",arrayOf(qty,unitCost,productId));log("تسجيل مشتريات","عملية $id / $total");db.setTransactionSuccessful();return id}finally{db.endTransaction()} }
    fun purchases():List<Purchase> { val out=mutableListOf<Purchase>();readableDatabase.rawQuery("SELECT id,supplier_name,created_at,total FROM purchases ORDER BY id DESC",null).use{c->while(c.moveToNext())out.add(Purchase(c.getLong(0),c.getString(1),c.getString(2),c.getDouble(3)))};return out }
    fun addCustomer(name:String,phone:String,address:String) { require(name.isNotBlank());val v=ContentValues().apply{put("name",name);put("phone",phone);put("address",address)};writableDatabase.insertOrThrow("customers",null,v);log("إضافة عميل",name) }
    fun customers():List<Customer> { val out=mutableListOf<Customer>();readableDatabase.rawQuery("SELECT c.id,c.name,COALESCE(c.phone,''),COALESCE(c.address,''),COALESCE((SELECT SUM(i.total-i.paid_amount) FROM invoices i WHERE i.customer_id=c.id),0) FROM customers c ORDER BY c.name",null).use{c->while(c.moveToNext())out.add(Customer(c.getLong(0),c.getString(1),c.getString(2),c.getString(3),c.getDouble(4)))};return out }
    fun recordPayment(customerId:Long,amount:Double,note:String) { require(amount>0){"أدخل مبلغاً صحيحاً"};val db=writableDatabase;db.beginTransaction();try{val balance=customerBalance(customerId);require(amount<=balance){"المبلغ أكبر من الدين المتبقي"};var remaining=amount;db.rawQuery("SELECT id,total,paid_amount FROM invoices WHERE customer_id=? AND total>paid_amount ORDER BY id",arrayOf(customerId.toString())).use{c->while(c.moveToNext()&&remaining>0.000001){val invoiceId=c.getLong(0);val due=c.getDouble(1)-c.getDouble(2);val applied=minOf(due,remaining);db.execSQL("UPDATE invoices SET paid_amount=paid_amount+? WHERE id=?",arrayOf(applied,invoiceId));remaining-=applied}};val v=ContentValues().apply{put("customer_id",customerId);put("created_at",now());put("amount",amount);put("note",note)};db.insertOrThrow("customer_payments",null,v);log("تسجيل سداد","عميل $customerId / مبلغ $amount");db.setTransactionSuccessful()}finally{db.endTransaction()} }
    private fun customerBalance(id:Long):Double { readableDatabase.rawQuery("SELECT COALESCE(SUM(total-paid_amount),0) FROM invoices WHERE customer_id=?",arrayOf(id.toString())).use{c->return if(c.moveToFirst())c.getDouble(0) else 0.0} }
    fun customerPayments(id:Long):List<CustomerPayment> { val out=mutableListOf<CustomerPayment>();readableDatabase.rawQuery("SELECT id,created_at,amount,COALESCE(note,'') FROM customer_payments WHERE customer_id=? ORDER BY id DESC",arrayOf(id.toString())).use{c->while(c.moveToNext())out.add(CustomerPayment(c.getLong(0),c.getString(1),c.getDouble(2),c.getString(3)))};return out }
    fun todaySales():Double { readableDatabase.rawQuery("SELECT COALESCE(SUM(total),0) FROM invoices WHERE date(created_at)=date('now','localtime')",null).use{c->return if(c.moveToFirst())c.getDouble(0)else 0.0} }
    fun totalDebts():Double { readableDatabase.rawQuery("SELECT COALESCE(SUM(total-paid_amount),0) FROM invoices WHERE customer_id IS NOT NULL",null).use{c->return if(c.moveToFirst())c.getDouble(0)else 0.0} }
    fun addExpense(title:String,category:String,amount:Double,note:String) {
        require(title.isNotBlank() && amount>0) { "أدخل اسم المصروف ومبلغاً صحيحاً" }
        val v=ContentValues().apply { put("title",title);put("category",category);put("amount",amount);put("created_at",now());put("note",note) }
        writableDatabase.insertOrThrow("expenses",null,v);log("تسجيل مصروف","$title / $amount")
    }
    fun expenses():List<Expense> { val out=mutableListOf<Expense>();readableDatabase.rawQuery("SELECT id,title,category,amount,created_at,COALESCE(note,'') FROM expenses ORDER BY id DESC",null).use{c->while(c.moveToNext())out.add(Expense(c.getLong(0),c.getString(1),c.getString(2),c.getDouble(3),c.getString(4),c.getString(5)))};return out }
    fun report(monthOnly:Boolean=false):PosReport {
        val where=if(monthOnly) "date(created_at)>=date('now','start of month','localtime')" else "date(created_at)=date('now','localtime')"
        val whereInvoice=if(monthOnly) "date(i.created_at)>=date('now','start of month','localtime')" else "date(i.created_at)=date('now','localtime')"
        fun scalar(sql:String):Double { readableDatabase.rawQuery(sql,null).use{c->return if(c.moveToFirst())c.getDouble(0) else 0.0} }
        val sales=scalar("SELECT COALESCE(SUM(total),0) FROM invoices WHERE $where")
        val cost=scalar("SELECT COALESCE(SUM(ii.unit_cost*ii.qty),0) FROM invoice_items ii JOIN invoices i ON i.id=ii.invoice_id WHERE $whereInvoice")
        val expensesTotal=scalar("SELECT COALESCE(SUM(amount),0) FROM expenses WHERE $where")
        val purchasesTotal=scalar("SELECT COALESCE(SUM(total),0) FROM purchases WHERE $where")
        val debts=scalar("SELECT COALESCE(SUM(total-paid_amount),0) FROM invoices WHERE customer_id IS NOT NULL")
        val count=scalar("SELECT COUNT(*) FROM invoices WHERE $where").toInt()
        val gross=sales-cost
        return PosReport(sales,cost,gross,expensesTotal,gross-expensesTotal,purchasesTotal,debts,count)
    }
    fun backupTo(context:Context,uri:Uri) { close(); context.contentResolver.openOutputStream(uri,"w")?.use { out -> FileInputStream(context.getDatabasePath("mobile_pos.db")).use { input -> input.copyTo(out) } } ?: error("تعذر فتح ملف النسخة الاحتياطية") }
    fun restoreFrom(context:Context,uri:Uri) { close(); val temp=java.io.File(context.cacheDir,"mobile_pos_restore.db"); context.contentResolver.openInputStream(uri)?.use { input -> FileOutputStream(temp).use { output -> input.copyTo(output) } } ?: error("تعذر قراءة ملف النسخة الاحتياطية"); val target=context.getDatabasePath("mobile_pos.db"); target.parentFile?.mkdirs(); temp.copyTo(target,true); temp.delete(); writableDatabase }
    private fun now()=SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.getDefault()).format(Date())
}

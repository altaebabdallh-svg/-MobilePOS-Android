package com.mobilepos.app

import android.os.Bundle
import android.net.Uri
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); val db=PosDatabase(this); setContent { MaterialTheme { PosApp(db) } } }
}
private enum class Page(val title:String) { HOME("الرئيسية"), SALE("الكاشير"), PRODUCTS("المنتجات"), PURCHASES("المشتريات"), SUPPLIERS("الموردون"), CUSTOMERS("العملاء"), INVOICES("الفواتير"), REPORTS("التقارير"), SETTINGS("الإعدادات"), EMPLOYEES("الموظفون"), AUDIT("سجل العمليات") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun PosApp(db:PosDatabase) {
    var user by remember { mutableStateOf<PosUser?>(null) }
    if(user==null){ LoginScreen(db){ user=it;db.setActor(it) }; return }
    val current=user!!; val isAdmin=current.role=="ADMIN"
    var page by remember { mutableStateOf(Page.HOME) }; var refresh by remember { mutableIntStateOf(0) }
    val ctx= LocalContext.current; val scope= rememberCoroutineScope()
    var printerIp by remember { mutableStateOf(ctx.getSharedPreferences("pos",0).getString("printer_ip","") ?: "") }
    val backupLauncher=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? -> if(uri!=null) runCatching{db.backupTo(ctx,uri)}.onSuccess{Toast.makeText(ctx,"تم إنشاء النسخة الاحتياطية",Toast.LENGTH_LONG).show()}.onFailure{Toast.makeText(ctx,"فشل النسخ: ${it.message}",Toast.LENGTH_LONG).show()} }
    val restoreLauncher=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? -> if(uri!=null) runCatching{db.restoreFrom(ctx,uri)}.onSuccess{refresh++;Toast.makeText(ctx,"تمت استعادة البيانات",Toast.LENGTH_LONG).show()}.onFailure{Toast.makeText(ctx,"فشلت الاستعادة: ${it.message}",Toast.LENGTH_LONG).show()} }
    val allowed=if(isAdmin) Page.values().toList() else listOf(Page.HOME,Page.SALE,Page.INVOICES)
    Scaffold(topBar={ TopAppBar(title={ Column { Text("Mobile POS",fontWeight=FontWeight.Bold);Text("${current.displayName} • ${if(isAdmin) "مدير" else "كاشير"}",style=MaterialTheme.typography.labelSmall) } },actions={TextButton(onClick={db.logout();user=null;page=Page.HOME}){Text("خروج")}}) }, bottomBar={
        NavigationBar { allowed.forEach { p -> NavigationBarItem(selected=page==p,onClick={page=p},icon={ Icon(when(p){Page.HOME->Icons.Default.Home;Page.SALE->Icons.Default.PointOfSale;Page.PRODUCTS->Icons.Default.Inventory2;Page.PURCHASES->Icons.Default.LocalShipping;Page.SUPPLIERS->Icons.Default.Store;Page.CUSTOMERS->Icons.Default.People;Page.INVOICES->Icons.Default.ReceiptLong;Page.REPORTS->Icons.Default.BarChart;Page.SETTINGS->Icons.Default.Settings;Page.EMPLOYEES->Icons.Default.ManageAccounts;Page.AUDIT->Icons.Default.History},null) },label={Text(p.title)}) } }
    }) { pad -> key(refresh) { Box(Modifier.padding(pad).fillMaxSize()) { when(page) {
        Page.HOME -> Home(db) { page=Page.SALE }
        Page.PRODUCTS -> Products(db) { refresh++ }
        Page.PURCHASES -> Purchases(db) { refresh++ }
        Page.SUPPLIERS -> Suppliers(db) { refresh++ }
        Page.CUSTOMERS -> Customers(db) { refresh++ }
        Page.SALE -> Sale(db) { id -> refresh++;page=Page.INVOICES;Toast.makeText(ctx,"تم حفظ الفاتورة رقم $id",Toast.LENGTH_LONG).show() }
        Page.REPORTS -> Reports(db,ctx,{backupLauncher.launch("MobilePOS_Backup_${System.currentTimeMillis()}.db")},{restoreLauncher.launch(arrayOf("*/*"))}) { refresh++ }
        Page.INVOICES -> Invoices(db,printerIp) { id -> scope.launch { val r=runCatching { withContext(Dispatchers.IO) { WifiPrinter.print(printerIp,db.invoiceText(id)) } }; Toast.makeText(ctx,if(r.isSuccess) "تم إرسال الفاتورة للطابعة" else "فشلت الطباعة: ${r.exceptionOrNull()?.message}",Toast.LENGTH_LONG).show() } }
        Page.SETTINGS -> Settings(printerIp) { printerIp=it;ctx.getSharedPreferences("pos",0).edit().putString("printer_ip",it).apply() }
        Page.EMPLOYEES -> Employees(db,current){refresh++}
        Page.AUDIT -> AuditScreen(db)
    } } } }
}

@Composable private fun LoginScreen(db:PosDatabase,onLogin:(PosUser)->Unit){
    var username by remember{mutableStateOf("admin")};var password by remember{mutableStateOf("")};var error by remember{mutableStateOf("")}
    Column(Modifier.fillMaxSize().padding(24.dp),verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally){
        Icon(Icons.Default.PointOfSale,null,Modifier.size(64.dp),tint=MaterialTheme.colorScheme.primary)
        Text("تسجيل الدخول",style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold)
        Text("نظام إدارة محل الهواتف",style=MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(20.dp))
        OutlinedTextField(username,{username=it},label={Text("اسم المستخدم")},singleLine=true,modifier=Modifier.fillMaxWidth())
        OutlinedTextField(password,{password=it},label={Text("كلمة المرور")},singleLine=true,visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation(),modifier=Modifier.fillMaxWidth())
        if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
        Button(onClick={val u=runCatching{db.login(username,password)}.getOrNull();if(u!=null){error="";onLogin(u)}else error="اسم المستخدم أو كلمة المرور غير صحيحة أو الحساب موقوف"},modifier=Modifier.fillMaxWidth().padding(top=12.dp)){Text("دخول")}
        Text("أول تشغيل: اسم المستخدم admin وكلمة المرور 12345678. غيّر كلمة المرور بعد الدخول.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.error,modifier=Modifier.padding(top=18.dp))
    }
}

@Composable private fun Employees(db:PosDatabase,current:PosUser,onChanged:()->Unit){
    var add by remember{mutableStateOf(false)};var changePass by remember{mutableStateOf(false)};var editing by remember{mutableStateOf<PosUser?>(null)};val list=db.users()
    Column(Modifier.fillMaxSize().padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
        Text("إدارة الموظفين والصلاحيات",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){Button(onClick={add=true}){Icon(Icons.Default.PersonAdd,null);Text("إضافة موظف")};OutlinedButton(onClick={changePass=true}){Text("تغيير كلمة مروري")}}
        Text("المدير يمتلك جميع الصلاحيات، والكاشير يقتصر على البيع وعرض الفواتير.",style=MaterialTheme.typography.bodySmall)
        LazyColumn(verticalArrangement=Arrangement.spacedBy(8.dp)){items(list,key={it.id}){u->Card{Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text(u.displayName,fontWeight=FontWeight.Bold);Text("${u.username} • ${if(u.role=="ADMIN")"مدير" else "كاشير"}");Text(if(u.active)"الحساب نشط" else "الحساب موقوف",color=if(u.active)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)};if(u.id!=current.id&&u.username!="admin")Column { TextButton(onClick={editing=u}){Text("تعديل")};TextButton(onClick={runCatching{db.setUserActive(u.id,!u.active)}.onSuccess{onChanged()}.onFailure{}}){Text(if(u.active)"إيقاف" else "تفعيل")} }}}}}
    }
    if(add){var name by remember{mutableStateOf("")};var username by remember{mutableStateOf("")};var pass by remember{mutableStateOf("")};var role by remember{mutableStateOf("CASHIER")};var err by remember{mutableStateOf("")}
        AlertDialog(onDismissRequest={add=false},title={Text("إضافة موظف")},text={Column(verticalArrangement=Arrangement.spacedBy(6.dp)){OutlinedTextField(name,{name=it},label={Text("الاسم الكامل")});OutlinedTextField(username,{username=it},label={Text("اسم المستخدم بالإنجليزية")});OutlinedTextField(pass,{pass=it},label={Text("كلمة المرور (8 أحرف على الأقل)")},visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation());Row(verticalAlignment=Alignment.CenterVertically){RadioButton(role=="CASHIER",{role="CASHIER"});Text("كاشير");RadioButton(role=="ADMIN",{role="ADMIN"});Text("مدير")};if(err.isNotBlank())Text(err,color=MaterialTheme.colorScheme.error)}},confirmButton={Button(onClick={runCatching{db.createUser(username,name,pass,role)}.onSuccess{add=false;onChanged()}.onFailure{err=it.message?:"تعذر إنشاء الحساب"}}){Text("إنشاء الحساب")}},dismissButton={TextButton(onClick={add=false}){Text("إلغاء")}})
    }
    editing?.let{target->var name by remember(target.id){mutableStateOf(target.displayName)};var role by remember(target.id){mutableStateOf(target.role)};var err by remember{mutableStateOf("")};AlertDialog(onDismissRequest={editing=null},title={Text("تعديل بيانات الموظف")},text={Column(verticalArrangement=Arrangement.spacedBy(6.dp)){OutlinedTextField(name,{name=it},label={Text("اسم الموظف")});Row(verticalAlignment=Alignment.CenterVertically){RadioButton(role=="CASHIER",{role="CASHIER"});Text("كاشير");RadioButton(role=="ADMIN",{role="ADMIN"});Text("مدير")};if(err.isNotBlank())Text(err,color=MaterialTheme.colorScheme.error)}},confirmButton={Button(onClick={runCatching{db.updateUser(target.id,name,role)}.onSuccess{editing=null;onChanged()}.onFailure{err=it.message?:"تعذر التعديل"}}){Text("حفظ التعديلات")}},dismissButton={TextButton(onClick={editing=null}){Text("إلغاء")}})}
    if(changePass){var old by remember{mutableStateOf("")};var fresh by remember{mutableStateOf("")};var err by remember{mutableStateOf("")};AlertDialog(onDismissRequest={changePass=false},title={Text("تغيير كلمة المرور")},text={Column(verticalArrangement=Arrangement.spacedBy(6.dp)){OutlinedTextField(old,{old=it},label={Text("كلمة المرور الحالية")},visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation());OutlinedTextField(fresh,{fresh=it},label={Text("كلمة المرور الجديدة")},visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation());if(err.isNotBlank())Text(err,color=MaterialTheme.colorScheme.error)}},confirmButton={Button(onClick={runCatching{db.changePassword(current.id,old,fresh)}.onSuccess{changePass=false}.onFailure{err=it.message?:"تعذر تغيير كلمة المرور"}}){Text("حفظ")}},dismissButton={TextButton(onClick={changePass=false}){Text("إلغاء")}})}
}

@Composable private fun AuditScreen(db:PosDatabase){val logs=db.auditLogs();Column(Modifier.fillMaxSize().padding(16.dp)){Text("سجل العمليات",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold);Text("آخر 300 عملية مسجلة",style=MaterialTheme.typography.bodySmall);Spacer(Modifier.height(10.dp));if(logs.isEmpty())Text("لا توجد عمليات مسجلة")else LazyColumn(verticalArrangement=Arrangement.spacedBy(6.dp)){items(logs,key={it.id}){a->Card{Column(Modifier.fillMaxWidth().padding(10.dp)){Text("${a.action} • ${a.username}",fontWeight=FontWeight.Bold);Text(a.details);Text(a.createdAt,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}}}}}}

@Composable private fun Home(db:PosDatabase,onSale:()->Unit) {
    Column(Modifier.fillMaxSize().padding(18.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        Text("مرحباً بك 👋",style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold);Text("ملخص نشاط المتجر")
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) { SummaryCard("مبيعات اليوم","${db.todaySales()} ج.س",Modifier.weight(1f));SummaryCard("عدد المنتجات","${db.products().size} صنف",Modifier.weight(1f)) }
        Card(shape=RoundedCornerShape(18.dp),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.primaryContainer)) { Column(Modifier.fillMaxWidth().padding(18.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) { Text("ابدأ عملية بيع جديدة",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold);Text("أضف المنتجات إلى السلة واحفظ الفاتورة.");Button(onClick=onSale,modifier=Modifier.fillMaxWidth()) { Icon(Icons.Default.PointOfSale,null);Text("فتح شاشة الكاشير") } } }
        Text("خصائص النظام",fontWeight=FontWeight.Bold);Text("✓ يعمل دون إنترنت");Text("✓ قاعدة بيانات محلية على الهاتف");Text("✓ طباعة حرارية عبر Wi-Fi")
    }
}
@Composable private fun SummaryCard(title:String,value:String,modifier:Modifier=Modifier) { Card(modifier) { Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) { Text(title,style=MaterialTheme.typography.bodySmall);Text(value,fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleMedium) } } }

@Composable private fun Products(db:PosDatabase,onChanged:()->Unit) {
    var add by remember { mutableStateOf(false) }; val list=db.products()
    Column(Modifier.fillMaxSize().padding(16.dp)) { Row(verticalAlignment=Alignment.CenterVertically) { Text("المنتجات والمخزون",fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleLarge,modifier=Modifier.weight(1f));Button(onClick={add=true}) { Icon(Icons.Default.Add,null);Text("إضافة") } };Spacer(Modifier.height(12.dp))
        if(list.isEmpty()) Text("لا توجد منتجات. اضغط إضافة لإدخال أول منتج.") else LazyColumn(verticalArrangement=Arrangement.spacedBy(8.dp)) { items(list,key={it.id}) { p -> Card { Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(p.name,fontWeight=FontWeight.Bold);Text("${p.code} • ${p.category}",style=MaterialTheme.typography.bodySmall);Text("شراء ${p.buy} | بيع ${p.sell} ج.س",style=MaterialTheme.typography.bodySmall) };Text("المخزون\n${p.qty}",fontWeight=FontWeight.Bold) } } } } }
    if(add) AddProductDialog({add=false}) { n,c,cat,b,s,q -> db.addProduct(n,c,cat,b,s,q);add=false;onChanged() }
}
@Composable private fun AddProductDialog(close:()->Unit,save:(String,String,String,Double,Double,Int)->Unit) {
    var name by remember { mutableStateOf("") };var code by remember { mutableStateOf("") };var cat by remember { mutableStateOf("إكسسوارات") };var buy by remember { mutableStateOf("") };var sell by remember { mutableStateOf("") };var qty by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest=close,title={Text("إضافة منتج")},text={ Column(verticalArrangement=Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(name,{name=it},label={Text("اسم المنتج *")},singleLine=true);OutlinedTextField(code,{code=it},label={Text("الباركود / الكود")},singleLine=true);OutlinedTextField(cat,{cat=it},label={Text("القسم")},singleLine=true)
        OutlinedTextField(buy,{buy=it},label={Text("سعر الشراء")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),singleLine=true);OutlinedTextField(sell,{sell=it},label={Text("سعر البيع *")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),singleLine=true);OutlinedTextField(qty,{qty=it},label={Text("الكمية *")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),singleLine=true)
    } },confirmButton={ Button(enabled=name.isNotBlank()&&sell.toDoubleOrNull()!=null&&(qty.toIntOrNull()?:-1)>=0,onClick={save(name.trim(),code.trim(),cat.trim(),buy.toDoubleOrNull()?:0.0,sell.toDouble(),qty.toInt())}) {Text("حفظ")} },dismissButton={TextButton(onClick=close){Text("إلغاء")}})
}

@Composable private fun Sale(db:PosDatabase,done:(Long)->Unit) {
    val context=LocalContext.current
    val products=db.products(); val customers=db.customers(); val cart=remember{mutableStateMapOf<Long,Int>()}
    var query by remember{mutableStateOf("")}; var checkout by remember{mutableStateOf(false)}
    val total=products.filter{cart.containsKey(it.id)}.sumOf{it.sell*(cart[it.id]?:0)}
    Column(Modifier.fillMaxSize().padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text("شاشة الكاشير",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
        OutlinedTextField(query,{query=it},modifier=Modifier.fillMaxWidth(),label={Text("بحث بالاسم أو الكود")},singleLine=true)
        LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            items(products.filter{(it.name.contains(query,true)||it.code.contains(query,true))&&it.qty>0},key={it.id}) { p ->
                Card { Row(Modifier.fillMaxWidth().padding(8.dp),verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)){Text(p.name,fontWeight=FontWeight.SemiBold);Text("${p.sell} ج.س • المتوفر ${p.qty}",style=MaterialTheme.typography.bodySmall)}
                    IconButton(onClick={if((cart[p.id]?:0)<p.qty)cart[p.id]=(cart[p.id]?:0)+1}){Icon(Icons.Default.AddCircle,null)}
                    Text("${cart[p.id]?:0}")
                    IconButton(onClick={val n=(cart[p.id]?:0)-1;if(n<=0)cart.remove(p.id)else cart[p.id]=n}){Icon(Icons.Default.RemoveCircleOutline,null)}
                } }
            }
        }
        Card { Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Text("الإجمالي: $total جنيه سوداني",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
            Button(enabled=cart.isNotEmpty(),onClick={checkout=true},modifier=Modifier.fillMaxWidth()){Text("متابعة الدفع")}
        } }
    }
    if(checkout) CheckoutDialog(customers,total,{checkout=false}) { customerId,paid ->
        runCatching{db.sell(cart.toMap(),customerId,paid)}.onSuccess{cart.clear();checkout=false;done(it)}.onFailure{Toast.makeText(context,it.message,Toast.LENGTH_LONG).show()}
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun CheckoutDialog(customers:List<Customer>,total:Double,close:()->Unit,confirm:(Long?,Double)->Unit) {
    var credit by remember{mutableStateOf(false)};var selected by remember{mutableStateOf(customers.firstOrNull()?.id ?: -1L)}
    var paid by remember{mutableStateOf(total.toString())};var expanded by remember{mutableStateOf(false)}
    val paidValue=paid.toDoubleOrNull() ?: -1.0
    AlertDialog(onDismissRequest=close,title={Text("تأكيد عملية البيع")},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text("الإجمالي: $total ج.س",fontWeight=FontWeight.Bold)
        Row(verticalAlignment=Alignment.CenterVertically){Checkbox(checked=credit,onCheckedChange={credit=it;paid=if(it)"0" else total.toString()});Text("بيع آجل / دفع جزئي")}
        if(credit){
            if(customers.isEmpty()) Text("أضف عميلاً من شاشة العملاء أولاً.") else {
                ExposedDropdownMenuBox(expanded=expanded,onExpandedChange={expanded=!expanded}) {
                    OutlinedTextField(customers.firstOrNull{it.id==selected}?.name?:"اختر العميل",{},readOnly=true,label={Text("العميل")},modifier=Modifier.menuAnchor().fillMaxWidth())
                    ExposedDropdownMenu(expanded=expanded,onDismissRequest={expanded=false}){customers.forEach{c->DropdownMenuItem(text={Text("${c.name} • عليه ${c.balance} ج.س")},onClick={selected=c.id;expanded=false})}}
                }
            }
            OutlinedTextField(paid,{paid=it},label={Text("المبلغ المدفوع الآن")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),singleLine=true)
            Text("المتبقي: ${if(paidValue in 0.0..total) total-paidValue else 0.0} ج.س")
        } else Text("طريقة الدفع: نقداً بالكامل")
    }},confirmButton={Button(enabled=if(credit)customers.isNotEmpty()&&selected>0&&paidValue in 0.0..total&&paidValue<total else true,onClick={confirm(if(credit)selected else null,if(credit)paidValue else total)}){Text("حفظ الفاتورة")}},dismissButton={TextButton(onClick=close){Text("إلغاء")}})
}


@Composable private fun Purchases(db:PosDatabase,onChanged:()->Unit) {
    var show by remember { mutableStateOf(false) }; val list=db.purchases()
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) { Text("المشتريات",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f)); Button(onClick={show=true}) { Icon(Icons.Default.Add,null);Text("تسجيل شراء") } }
        Spacer(Modifier.height(12.dp))
        if(list.isEmpty()) Text("لا توجد مشتريات. سجّل فاتورة شراء لإضافة الكمية للمخزون.") else LazyColumn(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            items(list,key={it.id}) { p -> Card { Column(Modifier.fillMaxWidth().padding(12.dp)) { Text("عملية شراء رقم ${p.id}",fontWeight=FontWeight.Bold);Text("المورد: ${p.supplier}");Text(p.date,style=MaterialTheme.typography.bodySmall);Text("الإجمالي: ${p.total} ج.س") } } }
        }
    }
    if(show) PurchaseDialog(db.products(),db.suppliers().map{it.name},{show=false}) { pid,supplier,qty,cost ->
        runCatching { db.addPurchase(pid,supplier,qty,cost) }.onSuccess { show=false;onChanged() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun PurchaseDialog(products:List<Product>,suppliers:List<String>,close:()->Unit,save:(Long,String,Int,Double)->Unit) {
    var productId by remember { mutableStateOf(products.firstOrNull()?.id ?: -1L) };var supplier by remember { mutableStateOf(suppliers.firstOrNull()?:"") }
    var qty by remember { mutableStateOf("1") };var cost by remember { mutableStateOf("") };var expanded by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest=close,title={Text("تسجيل فاتورة مشتريات")},text={Column(verticalArrangement=Arrangement.spacedBy(7.dp)) {
        if(products.isEmpty()) Text("أضف منتجاً أولاً من شاشة المنتجات.") else {
            ExposedDropdownMenuBox(expanded=expanded,onExpandedChange={expanded=!expanded}) {
                OutlinedTextField(products.firstOrNull{it.id==productId}?.name?:"اختر المنتج",{},readOnly=true,label={Text("المنتج")},modifier=Modifier.menuAnchor().fillMaxWidth())
                ExposedDropdownMenu(expanded=expanded,onDismissRequest={expanded=false}) { products.forEach { p -> DropdownMenuItem(text={Text("${p.name} • المتوفر ${p.qty}")},onClick={productId=p.id;cost=p.buy.toString();expanded=false}) } }
            }
            OutlinedTextField(supplier,{supplier=it},label={Text("اسم المورد")},singleLine=true)
            OutlinedTextField(qty,{qty=it},label={Text("الكمية المشتراة")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),singleLine=true)
            OutlinedTextField(cost,{cost=it},label={Text("تكلفة الوحدة")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),singleLine=true)
            Text("إجمالي الشراء: ${((qty.toIntOrNull()?:0)*(cost.toDoubleOrNull()?:0.0))} ج.س")
        }
    }},confirmButton={Button(enabled=products.isNotEmpty()&&supplier.isNotBlank()&&(qty.toIntOrNull()?:0)>0&&(cost.toDoubleOrNull()?:-1.0)>=0,onClick={save(productId,supplier.trim(),qty.toInt(),cost.toDouble())}){Text("حفظ وإضافة للمخزون")}},dismissButton={TextButton(onClick=close){Text("إلغاء")}})
}

@Composable private fun Suppliers(db:PosDatabase,onChanged:()->Unit) {
    var show by remember { mutableStateOf(false) };val list=db.suppliers()
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) { Text("الموردون",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f));Button(onClick={show=true}){Icon(Icons.Default.PersonAdd,null);Text("إضافة مورد")} }
        Spacer(Modifier.height(12.dp))
        if(list.isEmpty()) Text("لا يوجد موردون مسجلون بعد.") else LazyColumn(verticalArrangement=Arrangement.spacedBy(8.dp)) { items(list,key={it.id}) { s -> Card { Column(Modifier.fillMaxWidth().padding(12.dp)) { Text(s.name,fontWeight=FontWeight.Bold);if(s.phone.isNotBlank())Text("الهاتف: ${s.phone}");if(s.address.isNotBlank())Text("العنوان: ${s.address}") } } } }
    }
    if(show) { var name by remember { mutableStateOf("") };var phone by remember { mutableStateOf("") };var address by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest={show=false},title={Text("إضافة مورد")},text={Column(verticalArrangement=Arrangement.spacedBy(7.dp)){OutlinedTextField(name,{name=it},label={Text("اسم المورد *")});OutlinedTextField(phone,{phone=it},label={Text("رقم الهاتف")});OutlinedTextField(address,{address=it},label={Text("العنوان")})}},confirmButton={Button(enabled=name.isNotBlank(),onClick={db.addSupplier(name.trim(),phone.trim(),address.trim());show=false;onChanged()}){Text("حفظ المورد")}},dismissButton={TextButton(onClick={show=false}){Text("إلغاء")}})
    }
}

@Composable private fun Customers(db:PosDatabase,onChanged:()->Unit) {
    var showAdd by remember{mutableStateOf(false)}; var selected by remember{mutableStateOf<Customer?>(null)}
    val list=db.customers()
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically){Text("إدارة العملاء والديون",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f));Button(onClick={showAdd=true}){Icon(Icons.Default.PersonAdd,null);Text("إضافة عميل")}}
        Spacer(Modifier.height(8.dp));Text("إجمالي الديون: ${db.totalDebts()} ج.س",fontWeight=FontWeight.Bold,color=MaterialTheme.colorScheme.error)
        Spacer(Modifier.height(10.dp))
        if(list.isEmpty()) Text("لا يوجد عملاء. أضف عميلاً لتسجيل المبيعات الآجلة.") else LazyColumn(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            items(list,key={it.id}){c->Card(onClick={selected=c}){Column(Modifier.fillMaxWidth().padding(12.dp)){Text(c.name,fontWeight=FontWeight.Bold);if(c.phone.isNotBlank())Text("الهاتف: ${c.phone}");Text("الرصيد المستحق: ${c.balance} ج.س",color=if(c.balance>0)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)}}}
        }
    }
    if(showAdd){var name by remember{mutableStateOf("")};var phone by remember{mutableStateOf("")};var address by remember{mutableStateOf("")}
        AlertDialog(onDismissRequest={showAdd=false},title={Text("إضافة عميل")},text={Column(verticalArrangement=Arrangement.spacedBy(7.dp)){OutlinedTextField(name,{name=it},label={Text("اسم العميل *")});OutlinedTextField(phone,{phone=it},label={Text("رقم الهاتف")});OutlinedTextField(address,{address=it},label={Text("العنوان")})}},confirmButton={Button(enabled=name.isNotBlank(),onClick={db.addCustomer(name.trim(),phone.trim(),address.trim());showAdd=false;onChanged()}){Text("حفظ العميل")}},dismissButton={TextButton(onClick={showAdd=false}){Text("إلغاء")}})
    }
    selected?.let{c->CustomerDetails(db,c,{selected=null}){onChanged();selected=db.customers().firstOrNull{it.id==c.id}}}
}

@Composable private fun CustomerDetails(db:PosDatabase,customer:Customer,close:()->Unit,onChanged:()->Unit) {
    var payment by remember{mutableStateOf(false)};var amount by remember{mutableStateOf("")};var note by remember{mutableStateOf("سداد دين")}
    val current=db.customers().firstOrNull{it.id==customer.id}?:customer;val history=db.customerPayments(customer.id)
    AlertDialog(onDismissRequest=close,title={Text("حساب العميل: ${customer.name}")},text={Column(verticalArrangement=Arrangement.spacedBy(7.dp)){
        Text("الرصيد المتبقي: ${current.balance} ج.س",fontWeight=FontWeight.Bold,color=MaterialTheme.colorScheme.error)
        if(current.phone.isNotBlank())Text("الهاتف: ${current.phone}")
        Text("سجل الدفعات",fontWeight=FontWeight.Bold)
        if(history.isEmpty())Text("لا توجد دفعات مسجلة") else LazyColumn(Modifier.heightIn(max=150.dp)){items(history,key={it.id}){h->Text("${h.date} • ${h.amount} ج.س • ${h.note}")}}
        if(payment){OutlinedTextField(amount,{amount=it},label={Text("مبلغ السداد")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal));OutlinedTextField(note,{note=it},label={Text("ملاحظة")})}
    }},confirmButton={if(payment) Button(enabled=(amount.toDoubleOrNull()?:0.0)>0,onClick={runCatching{db.recordPayment(customer.id,amount.toDouble(),note)}.onSuccess{payment=false;amount="";onChanged()}}){Text("تسجيل السداد")} else Button(enabled=current.balance>0,onClick={payment=true}){Text("تسجيل دفعة")}},dismissButton={TextButton(onClick=close){Text("إغلاق")}})
}

@Composable private fun Invoices(db:PosDatabase,ip:String,print:(Long)->Unit) {
    val list=db.invoices();Column(Modifier.fillMaxSize().padding(16.dp)) { Text("الفواتير",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold);Spacer(Modifier.height(12.dp));if(list.isEmpty()) Text("لا توجد فواتير حتى الآن.") else LazyColumn(verticalArrangement=Arrangement.spacedBy(8.dp)){items(list,key={it.id}){v->Card{Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text("فاتورة رقم ${v.id}",fontWeight=FontWeight.Bold);Text(v.date,style=MaterialTheme.typography.bodySmall);Text("${v.total} ج.س • ${v.count} قطعة");Text("${v.paymentType} • مدفوع ${v.paid} • متبقي ${v.total-v.paid}",style=MaterialTheme.typography.bodySmall);if(v.customer.isNotBlank())Text("العميل: ${v.customer}",style=MaterialTheme.typography.bodySmall)};IconButton(enabled=ip.isNotBlank(),onClick={print(v.id)}){Icon(Icons.Default.Print,"طباعة")}}}}} }
}
@Composable private fun Reports(db:PosDatabase,context:android.content.Context,backup:()->Unit,restore:()->Unit,onChanged:()->Unit) {
    var month by remember { mutableStateOf(false) }; var addExpense by remember { mutableStateOf(false) }
    val r=db.report(month); val expenses=db.expenses()
    Column(Modifier.fillMaxSize().padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Text("التقارير والأرباح",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { FilterChip(selected=!month,onClick={month=false},label={Text("اليوم")});FilterChip(selected=month,onClick={month=true},label={Text("هذا الشهر")}) }
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { SummaryCard("المبيعات","${r.sales} ج.س",Modifier.weight(1f));SummaryCard("تكلفة البضاعة","${r.cost} ج.س",Modifier.weight(1f)) }
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { SummaryCard("الربح الإجمالي","${r.grossProfit} ج.س",Modifier.weight(1f));SummaryCard("المصروفات","${r.expenses} ج.س",Modifier.weight(1f)) }
        Card(colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.primaryContainer)) { Column(Modifier.fillMaxWidth().padding(14.dp)) { Text("صافي الربح",fontWeight=FontWeight.Bold);Text("${r.netProfit} جنيه سوداني",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold) } }
        Text("عدد الفواتير: ${r.invoiceCount}   •   المشتريات: ${r.purchases} ج.س")
        Text("الديون القائمة: ${r.debts} ج.س",color=MaterialTheme.colorScheme.error,fontWeight=FontWeight.Bold)
        Row(verticalAlignment=Alignment.CenterVertically) { Text("المصروفات",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f));Button(onClick={addExpense=true}){Icon(Icons.Default.Add,null);Text("إضافة مصروف")} }
        if(expenses.isEmpty()) Text("لا توجد مصروفات مسجلة.") else LazyColumn(Modifier.weight(1f,false),verticalArrangement=Arrangement.spacedBy(6.dp)) { items(expenses.take(30),key={it.id}) { e -> Card { Row(Modifier.fillMaxWidth().padding(10.dp),verticalAlignment=Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(e.title,fontWeight=FontWeight.Bold);Text("${e.category} • ${e.date}",style=MaterialTheme.typography.bodySmall) };Text("${e.amount} ج.س") } } } }
        HorizontalDivider()
        Text("النسخ الاحتياطي وحماية البيانات",fontWeight=FontWeight.Bold)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { OutlinedButton(onClick=backup,modifier=Modifier.weight(1f)){Icon(Icons.Default.Backup,null);Text("نسخ احتياطي")};OutlinedButton(onClick=restore,modifier=Modifier.weight(1f)){Icon(Icons.Default.Restore,null);Text("استعادة نسخة")} }
        Text("احفظ النسخة في مكان آمن. الاستعادة تستبدل قاعدة البيانات الحالية بالنسخة المختارة.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.error)
    }
    if(addExpense) ExpenseDialog({addExpense=false}) { title,category,amount,note -> runCatching{db.addExpense(title,category,amount,note)}.onSuccess{addExpense=false;onChanged()}.onFailure{Toast.makeText(context,it.message,Toast.LENGTH_LONG).show()} }
}

@Composable private fun ExpenseDialog(close:()->Unit,save:(String,String,Double,String)->Unit) {
    var title by remember{mutableStateOf("")};var category by remember{mutableStateOf("تشغيل")};var amount by remember{mutableStateOf("")};var note by remember{mutableStateOf("")}
    AlertDialog(onDismissRequest=close,title={Text("تسجيل مصروف")},text={Column(verticalArrangement=Arrangement.spacedBy(7.dp)){OutlinedTextField(title,{title=it},label={Text("اسم المصروف")},singleLine=true);OutlinedTextField(category,{category=it},label={Text("التصنيف")},singleLine=true);OutlinedTextField(amount,{amount=it},label={Text("المبلغ بالجنيه السوداني")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),singleLine=true);OutlinedTextField(note,{note=it},label={Text("ملاحظات")},singleLine=true)}},confirmButton={Button(enabled=title.isNotBlank()&&(amount.toDoubleOrNull()?:0.0)>0,onClick={save(title.trim(),category.trim(),amount.toDouble(),note.trim())}){Text("حفظ المصروف")}},dismissButton={TextButton(onClick=close){Text("إلغاء")}})
}

@Composable private fun Settings(ip:String,save:(String)->Unit) { var value by remember(ip){mutableStateOf(ip)};Column(Modifier.fillMaxSize().padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){Text("إعدادات الطابعة",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold);Text("أدخل عنوان IP للطابعة الحرارية على شبكة Wi-Fi.");OutlinedTextField(value,{value=it},label={Text("IP الطابعة")},placeholder={Text("192.168.1.100")},modifier=Modifier.fillMaxWidth(),singleLine=true);Button(onClick={save(value.trim())},modifier=Modifier.fillMaxWidth()){Text("حفظ")};Text("المنفذ الافتراضي 9100. يجب أن يكون الهاتف والطابعة على الشبكة نفسها.",style=MaterialTheme.typography.bodySmall);HorizontalDivider();Text("ملاحظة: دعم العربية يعتمد على موديل الطابعة والترميز الذي تدعمه. يلزم اختبار الطباعة قبل الاستخدام التجاري.",style=MaterialTheme.typography.bodySmall)} }

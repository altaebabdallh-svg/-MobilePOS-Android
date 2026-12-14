#!/usr/bin/env python3
"""Static preflight checks for the Mobile POS Android source tree."""
from pathlib import Path
import re, sys, xml.etree.ElementTree as ET
root = Path(__file__).resolve().parent
checks = []
def check(name, ok, detail=""):
    checks.append((name, bool(ok), detail))

manifest = root / "app/src/main/AndroidManifest.xml"
gradle = root / "app/build.gradle.kts"
db = root / "app/src/main/java/com/mobilepos/app/Database.kt"
activity = root / "app/src/main/java/com/mobilepos/app/MainActivity.kt"
for f in (manifest, gradle, db, activity):
    check(f"وجود {f.relative_to(root)}", f.is_file())
try:
    ET.parse(manifest)
    check("صيغة AndroidManifest XML", True)
except Exception as e:
    check("صيغة AndroidManifest XML", False, str(e))

g = gradle.read_text(encoding="utf-8") if gradle.exists() else ""
d = db.read_text(encoding="utf-8") if db.exists() else ""
a = activity.read_text(encoding="utf-8") if activity.exists() else ""
check("إعداد Kotlin/Compose", 'org.jetbrains.kotlin.plugin.compose' in g and 'compose = true' in g)
check("إصدار التطبيق 1.0.6", 'versionCode = 6' in g and 'versionName = "1.0.6"' in g)
check("قاعدة البيانات SQLite إصدار 5", bool(re.search(r'SQLiteOpenHelper\(context,\s*"mobile_pos.db",\s*null,\s*5\)', d)))
for token, label in [("createSecurityTables", "جداول الموظفين"), ("audit_log", "سجل العمليات"), ("recordPayment", "دفعات العملاء"), ("backupTo", "النسخ الاحتياطي"), ("restoreFrom", "استعادة النسخة"), ("fun report", "التقارير")]:
    check(label, token in d)
for token, label in [("LoginScreen", "واجهة تسجيل الدخول"), ("Employees", "إدارة الموظفين"), ("Reports", "واجهة التقارير"), ("WifiPrinter", "تكامل الطابعة")]:
    check(label, token in a or token == "WifiPrinter" and (root / "app/src/main/java/com/mobilepos/app/WifiPrinter.kt").exists())

for name, ok, detail in checks:
    print(("PASS" if ok else "FAIL") + "  " + name + (f" — {detail}" if detail else ""))
failed = sum(not ok for _, ok, _ in checks)
print(f"\nالنتيجة: {len(checks)-failed}/{len(checks)} فحوصات ثابتة ناجحة")
print("تنبيه: هذه الفحوصات لا تستبدل بناء Gradle أو الاختبار على هاتف فعلي.")
sys.exit(1 if failed else 0)

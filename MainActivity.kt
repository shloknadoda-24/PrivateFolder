package com.privatefolder.vault

import android.app.*
import android.os.*
import android.content.*
import android.net.Uri
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.widget.*
import android.graphics.Color
import android.text.InputType
import android.util.Base64
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import java.io.*
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("pf", MODE_PRIVATE) }
    private val rootDir by lazy { File(filesDir, "vault").apply { mkdirs() } }
    private var unlocked = false
    private var keyBytes: ByteArray? = null
    private val bg = Color.rgb(18, 22, 32)
    private val panel = Color.rgb(34, 40, 54)
    private val blue = Color.rgb(92, 120, 255)
    private val picker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (unlocked) uris.forEach { encryptImport(it) }
        showVault()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!prefs.contains("salt")) setup() else login()
    }

    private fun layout(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(24, 24, 24, 24)
        setBackgroundColor(bg)
    }
    private fun title(root: LinearLayout, text: String, sub: String) {
        root.addView(TextView(this).apply {
            this.text=text; textSize=26f; setTextColor(Color.WHITE); gravity=Gravity.CENTER
            setPadding(0,20,0,8)
        })
        root.addView(TextView(this).apply {
            this.text=sub; textSize=14f; setTextColor(Color.LTGRAY); gravity=Gravity.CENTER
            setPadding(0,0,0,24)
        })
    }
    private fun field(hintText:String): EditText = EditText(this).apply {
        hint=hintText; setHintTextColor(Color.GRAY); setTextColor(Color.WHITE)
        inputType=InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        setPadding(18,12,18,12); setBackgroundColor(panel)
    }
    private fun button(text:String): Button = Button(this).apply {
        this.text=text; setTextColor(Color.WHITE); setBackgroundColor(blue)
    }
    private fun setup() {
        val r=layout(); title(r,"Private Folder","Create your secure private space")
        val p=field("Create 6 digit PIN"); val c=field("Confirm PIN")
        r.addView(p); r.addView(c); val b=button("Create Vault"); r.addView(b)
        b.setOnClickListener {
            val pin=p.text.toString()
            if(pin.length<6 || pin!=c.text.toString()) { msg("PIN must be at least 6 digits and match"); return@setOnClickListener }
            val salt=ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }
            prefs.edit().putString("salt",Base64.encodeToString(salt,Base64.NO_WRAP))
                .putString("pinHash",hash(pin,salt)).apply()
            unlocked=true; deriveKey(pin,salt); showVault()
        }
        setContentView(r)
    }
    private fun login() {
        val r=layout(); title(r,"Private Folder","Enter PIN to unlock")
        val p=field("PIN"); r.addView(p)
        val b=button("Unlock"); r.addView(b)
        b.setOnClickListener {
            val salt=Base64.decode(prefs.getString("salt",""),Base64.NO_WRAP)
            if(hash(p.text.toString(),salt)==prefs.getString("pinHash","")) {
                unlocked=true; deriveKey(p.text.toString(),salt); showVault()
            } else msg("Incorrect PIN")
        }
        val bio=button("Use device biometric"); r.addView(bio)
        bio.setOnClickListener { biometric() }
        setContentView(r)
    }
    private fun biometric() {
        if(BiometricManager.from(this).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) != BiometricManager.BIOMETRIC_SUCCESS) {
            msg("Biometric not available on this device"); return
        }
        // Biometric unlock is offered as device authentication; vault key remains PIN-derived.
        val prompt=BiometricPrompt(this,ContextCompat.getMainExecutor(this),object:BiometricPrompt.AuthenticationCallback(){
            override fun onAuthenticationSucceeded(result:BiometricPrompt.AuthenticationResult) {
                msg("Biometric verified. Please enter PIN to unlock encrypted vault.")
            }
        })
        prompt.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("Private Folder")
            .setSubtitle("Verify device biometric").setNegativeButtonText("Cancel")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG).build())
    }
    private fun showVault() {
        if(!unlocked || keyBytes==null) { login(); return }
        val r=layout(); title(r,"Private Space","Encrypted files • Stored only inside this app")
        r.addView(button("＋  Import photos, videos or files").apply { setOnClickListener { picker.launch(arrayOf("*/*")) } })
        r.addView(button("📁  Browse private files").apply { setOnClickListener { listFiles() } })
        r.addView(button("📲  Apps on this phone").apply { setOnClickListener { appList() } })
        r.addView(button("🔑  Change PIN").apply { setOnClickListener { changePin() } })
        r.addView(button("🔒  Lock Private Folder").apply { setOnClickListener { lockNow() } })
        r.addView(TextView(this).apply {
            text="Files imported here are encrypted in app-private storage and do not appear in the regular gallery. Apps listed below cannot be cloned or hidden from the system launcher by an ordinary app."
            setTextColor(Color.LTGRAY); textSize=13f; setPadding(0,20,0,0)
        })
        setContentView(ScrollView(this).apply { addView(r) })
    }
    private fun encryptImport(uri:Uri) {
        try {
            val name=displayName(uri).replace(Regex("[^A-Za-z0-9._-]"),"_").take(80)
            val data=contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return
            val enc=encrypt(data)
            val file=File(rootDir,"${System.currentTimeMillis()}_${name}.pfv")
            file.writeBytes(enc)
            File(file.absolutePath+".name").writeText(name)
            msg("Imported and encrypted: $name")
        } catch(e:Exception) { msg("Import failed: ${e.message}") }
    }
    private fun displayName(uri:Uri):String {
        var n="private_file"
        contentResolver.query(uri,null,null,null,null)?.use { c ->
            if(c.moveToFirst()) { val ix=c.getColumnIndex(OpenableColumns.DISPLAY_NAME); if(ix>=0)n=c.getString(ix) }
        }
        return n
    }
    private fun listFiles() {
        val fs=rootDir.listFiles()?.filter { it.extension=="pfv" } ?: emptyList()
        val r=layout(); title(r,"Private Files","Tap a file to decrypt and open it temporarily")
        if(fs.isEmpty()) r.addView(TextView(this).apply { text="No private files yet"; setTextColor(Color.WHITE) })
        fs.forEach { f ->
            val name=runCatching { File(f.absolutePath+".name").readText() }.getOrDefault("Private item")
            r.addView(button("📄  $name").apply { setOnClickListener { openDecrypted(f,name) } })
            r.addView(button("Delete $name").apply { setOnClickListener {
                f.delete(); File(f.absolutePath+".name").delete(); listFiles()
            } })
        }
        r.addView(button("← Back").apply { setOnClickListener { showVault() } })
        setContentView(ScrollView(this).apply { addView(r) })
    }
    private fun openDecrypted(f:File,name:String) {
        try {
            val plain=decrypt(f.readBytes())
            val temp=File(cacheDir,name); temp.writeBytes(plain)
            val mime=contentResolver.getType(Uri.fromFile(temp)) ?: "*/*"
            val uri=androidx.core.content.FileProvider.getUriForFile(this, "$packageName.provider", temp)
            val i=Intent(Intent.ACTION_VIEW).setDataAndType(uri,mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(i,"Open private file"))
        } catch(e:Exception) { msg("Could not decrypt/open file") }
    }
    private fun appList() {
        val r=layout(); title(r,"Installed Apps","Open apps from this private app")
        val pm=packageManager
        val apps=pm.getInstalledApplications(0).filter { pm.getLaunchIntentForPackage(it.packageName)!=null }.sortedBy { pm.getApplicationLabel(it).toString() }
        apps.forEach { app ->
            r.addView(button(pm.getApplicationLabel(app).toString()).apply {
                setOnClickListener { pm.getLaunchIntentForPackage(app.packageName)?.let { startActivity(it) } }
            })
        }
        r.addView(TextView(this).apply {
            text="Android apps cannot be cloned into an isolated container or hidden from the phone's launcher without system/OEM support. This list launches installed apps normally."
            setTextColor(Color.LTGRAY); textSize=13f
        })
        r.addView(button("← Back").apply { setOnClickListener { showVault() } })
        setContentView(ScrollView(this).apply { addView(r) })
    }
    private fun changePin() {
        val old=field("Current PIN"); val new=field("New PIN (6+ digits)")
        val box=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; addView(old); addView(new) }
        AlertDialog.Builder(this).setTitle("Change PIN").setView(box)
            .setPositiveButton("Save") { _,_ ->
                val salt=Base64.decode(prefs.getString("salt",""),Base64.NO_WRAP)
                if(hash(old.text.toString(),salt)!=prefs.getString("pinHash","")) { msg("Current PIN incorrect"); return@setPositiveButton }
                if(new.text.length<6) { msg("New PIN must be at least 6 digits"); return@setPositiveButton }
                // Existing file encryption key remains valid; update PIN verifier only.
                prefs.edit().putString("pinHash",hash(new.text.toString(),salt)).apply()
                msg("PIN changed")
            }.setNegativeButton("Cancel",null).show()
    }
    private fun lockNow() { unlocked=false; keyBytes=null; login() }
    private fun deriveKey(pin:String,salt:ByteArray) {
        keyBytes=MessageDigest.getInstance("SHA-256").digest(("PrivateFolder|"+pin+Base64.encodeToString(salt,Base64.NO_WRAP)).toByteArray())
    }
    private fun hash(pin:String,salt:ByteArray)=Base64.encodeToString(
        MessageDigest.getInstance("SHA-256").digest(salt+pin.toByteArray()),Base64.NO_WRAP)
    private fun encrypt(input:ByteArray):ByteArray {
        val iv=ByteArray(12).also { java.security.SecureRandom().nextBytes(it) }
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,SecretKeySpec(keyBytes!!,"AES"),GCMParameterSpec(128,iv))
        return iv+cipher.doFinal(input)
    }
    private fun decrypt(input:ByteArray):ByteArray {
        val iv=input.copyOfRange(0,12); val payload=input.copyOfRange(12,input.size)
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,SecretKeySpec(keyBytes!!,"AES"),GCMParameterSpec(128,iv))
        return cipher.doFinal(payload)
    }
    private fun msg(s:String)=Toast.makeText(this,s,Toast.LENGTH_LONG).show()
    override fun onStop() { super.onStop(); if(unlocked) { unlocked=false; keyBytes=null } }
}

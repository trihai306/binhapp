package com.tencongty.autobottiktok

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import org.json.JSONArray
import org.json.JSONObject

data class Account(
    val username: String
)

class AccountManagerActivity : AppCompatActivity() {
    
    private lateinit var recyclerView: RecyclerView
    private lateinit var adapter: AccountListAdapter
    private lateinit var sharedPreferences: SharedPreferences
    private lateinit var emptyStateText: android.widget.TextView
    private lateinit var accountCountText: android.widget.TextView
    private lateinit var fabAddAccount: com.google.android.material.floatingactionbutton.FloatingActionButton
    private val accounts = mutableListOf<Account>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_account_manager)

        setupToolbar()
        initializeSharedPreferences()
        setupRecyclerView()
        setupFab()
        loadAccounts()
        updateEmptyState()
    }

    private fun setupFab() {
        fabAddAccount = findViewById(R.id.fabAddAccount)
        fabAddAccount.setOnClickListener {
            showAddAccountDialog()
        }
    }

    private fun setupToolbar() {
        val toolbar = findViewById<com.google.android.material.appbar.MaterialToolbar>(R.id.toolbar)
        toolbar?.setNavigationOnClickListener {
            finish()
        }
    }

    companion object {
        private const val MAX_ACCOUNTS = 8 // Giới hạn 8 tài khoản
    }
    
    private fun initializeSharedPreferences() {
        sharedPreferences = getSharedPreferences("TikTokAccounts", Context.MODE_PRIVATE)
    }

    private fun setupRecyclerView() {
        recyclerView = findViewById(R.id.recyclerView)
        adapter = AccountListAdapter(
            accounts = accounts,
            onItemClick = { account ->
                showAccountDetails(account)
            },
            onItemDelete = { account ->
                deleteAccount(account)
            }
        )
        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = adapter
    }

    private fun loadAccounts() {
        emptyStateText = findViewById(R.id.emptyStateText)
        accountCountText = findViewById(R.id.accountCountText)
        
        val accountsJson = sharedPreferences.getString("accounts", "[]")
        val jsonArray = JSONArray(accountsJson)
        
        accounts.clear()
        for (i in 0 until jsonArray.length()) {
            val jsonObject = jsonArray.getJSONObject(i)
            val account = Account(
                username = jsonObject.getString("username")
            )
            accounts.add(account)
        }
        
        adapter.notifyDataSetChanged()
        updateEmptyState()
        updateAccountCount()
    }

    private fun updateEmptyState() {
        emptyStateText.visibility = if (accounts.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE
    }
    
    private fun updateAccountCount() {
        accountCountText.text = "${accounts.size}/$MAX_ACCOUNTS tài khoản"
        
        // Đổi màu theo số lượng
        if (accounts.size >= MAX_ACCOUNTS) {
            accountCountText.setTextColor(getColor(android.R.color.holo_red_light))
        } else if (accounts.size >= MAX_ACCOUNTS - 2) {
            accountCountText.setTextColor(getColor(android.R.color.holo_orange_light))
        } else {
            accountCountText.setTextColor(getColor(android.R.color.white))
        }
    }

    private fun saveAccounts() {
        val jsonArray = JSONArray()
        accounts.forEach { account ->
            val jsonObject = JSONObject().apply {
                put("username", account.username)
            }
            jsonArray.put(jsonObject)
        }
        
        sharedPreferences.edit()
            .putString("accounts", jsonArray.toString())
            .apply()
    }

    private fun showAddAccountDialog() {
        val dialogView = layoutInflater.inflate(R.layout.dialog_add_account, null)
        
        val usernameInput = dialogView.findViewById<TextInputEditText>(R.id.usernameInput)

        MaterialAlertDialogBuilder(this)
            .setTitle("Thêm tài khoản mới")
            .setView(dialogView)
            .setPositiveButton("Lưu") { dialog: android.content.DialogInterface, _: Int ->
                val username = usernameInput.text.toString().trim()

                if (username.isEmpty()) {
                    Toast.makeText(this, "⚠ Vui lòng nhập username", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }

                // Kiểm tra giới hạn 8 accounts
                if (accounts.size >= MAX_ACCOUNTS) {
                    MaterialAlertDialogBuilder(this)
                        .setTitle("⚠ Đã đạt giới hạn")
                        .setMessage("Bạn đã có tối đa $MAX_ACCOUNTS tài khoản. Vui lòng xóa một tài khoản trước khi thêm mới.")
                        .setPositiveButton("Đóng", null)
                        .show()
                    return@setPositiveButton
                }

                // Check if username already exists
                if (accounts.any { it.username == username }) {
                    Toast.makeText(this, "⚠ Tài khoản đã tồn tại", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }

                val account = Account(
                    username = username
                )

                accounts.add(account)
                saveAccounts()
                adapter.notifyItemInserted(accounts.size - 1)
                updateEmptyState()
                updateAccountCount()
                
                // Hiển thị thông tin còn lại
                val remaining = MAX_ACCOUNTS - accounts.size
                Toast.makeText(this, "✅ Thêm tài khoản thành công. Còn $remaining slot.", Toast.LENGTH_LONG).show()
            }
            .setNegativeButton("Hủy", null)
            .show()
    }

    private fun showAccountDetails(account: Account) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Chi tiết tài khoản")
            .setMessage("Username: ${account.username}")
            .setPositiveButton("Đóng", null)
            .show()
    }

    private fun deleteAccount(account: Account) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Xác nhận xóa")
            .setMessage("Bạn có chắc chắn muốn xóa tài khoản ${account.username}?")
            .setPositiveButton("Xóa") { _, _ ->
                val position = accounts.indexOf(account)
                accounts.remove(account)
                saveAccounts()
                adapter.notifyItemRemoved(position)
                updateEmptyState()
                updateAccountCount()
                Toast.makeText(this, "✅ Xóa tài khoản thành công", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Hủy", null)
            .show()
    }

    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.menu_account_manager, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            android.R.id.home -> {
                finish()
                true
            }
            R.id.action_add_account -> {
                showAddAccountDialog()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }
}

class AccountListAdapter(
    private val accounts: List<Account>,
    private val onItemClick: (Account) -> Unit,
    private val onItemDelete: (Account) -> Unit
) : RecyclerView.Adapter<AccountListAdapter.ViewHolder>() {

    class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView)

    override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): ViewHolder {
        val view = android.view.LayoutInflater.from(parent.context)
            .inflate(R.layout.item_account, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val account = accounts[position]
        
        val usernameTextView = holder.itemView.findViewById<android.widget.TextView>(R.id.usernameTextView)
        val deleteButton = holder.itemView.findViewById<android.widget.ImageButton>(R.id.deleteButton)

        usernameTextView.text = account.username

        holder.itemView.setOnClickListener {
            onItemClick(account)
        }

        deleteButton.setOnClickListener {
            onItemDelete(account)
        }
    }

    override fun getItemCount() = accounts.size
}

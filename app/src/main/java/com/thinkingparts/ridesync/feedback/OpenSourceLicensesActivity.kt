package com.thinkingparts.ridesync.feedback

import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import com.thinkingparts.ridesync.R
import com.thinkingparts.ridesync.databinding.ActivityOpenSourceLicensesBinding
import com.thinkingparts.ridesync.telemetry.AppTelemetry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Displays readable third-party dependency inventory and open-source/SDK license notices
 * bundled cleanly inside assets/third_party_notices.txt.
 */
class OpenSourceLicensesActivity : AppCompatActivity() {

    private lateinit var binding: ActivityOpenSourceLicensesBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityOpenSourceLicensesBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyInsets()
        binding.btnBackLicenses.setOnClickListener { finish() }
        loadNotices()
    }

    override fun onResume() {
        super.onResume()
        AppTelemetry.trackScreenView("open_source_licenses", "OpenSourceLicensesActivity")
    }

    private fun applyInsets() {
        val density = resources.displayMetrics.density
        val headerBaseTop = (10 * density).toInt()
        val contentBaseBottom = (24 * density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, windowInsets ->
            val bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.layoutLicensesHeader.updatePadding(top = headerBaseTop + bars.top)
            binding.scrollLicenses.updatePadding(bottom = contentBaseBottom + bars.bottom)
            windowInsets
        }
    }

    private fun loadNotices() {
        binding.progressLicenses.visibility = View.VISIBLE
        lifecycleScope.launch {
            val content = withContext(Dispatchers.IO) {
                runCatching {
                    assets.open(NOTICES_ASSET_FILE).bufferedReader(Charsets.UTF_8).use {
                        it.readText()
                    }
                }.getOrNull()
            }
            binding.progressLicenses.visibility = View.GONE
            binding.tvLicensesContent.text = content?.takeIf { it.isNotBlank() }
                ?: getString(R.string.open_source_licenses_unavailable)
        }
    }

    companion object {
        const val NOTICES_ASSET_FILE = "third_party_notices.txt"
    }
}

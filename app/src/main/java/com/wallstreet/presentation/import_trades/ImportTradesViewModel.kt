package com.wallstreet.presentation.import_trades

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wallstreet.core.result.Result
import com.wallstreet.domain.csv.CsvImportResult
import com.wallstreet.domain.csv.TradeCsvImporter
import com.wallstreet.domain.repository.AuthRepository
import com.wallstreet.domain.repository.TradeRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

sealed interface ImportUiState {
    data object Start : ImportUiState
    data object Working : ImportUiState
    data class Problem(val message: String) : ImportUiState
    data class Preview(val result: CsvImportResult.Ready) : ImportUiState
    data class Done(val count: Int) : ImportUiState
}

class ImportTradesViewModel(
    private val context: Context,
    private val authRepository: AuthRepository,
    private val tradeRepository: TradeRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow<ImportUiState>(ImportUiState.Start)
    val uiState: StateFlow<ImportUiState> = _uiState.asStateFlow()

    fun onFilePicked(uri: Uri) {
        val userId = authRepository.getCurrentUser()?.id ?: return
        _uiState.value = ImportUiState.Working
        viewModelScope.launch {
            _uiState.value = try {
                val bytes = withContext(Dispatchers.IO) { readLimited(uri) }
                when {
                    bytes == null -> ImportUiState.Problem("This file is too large. Export a shorter period and import it in parts.")
                    isSpreadsheet(bytes) -> ImportUiState.Problem(
                        "This is an Excel file. Open it, choose Save As or Download, pick CSV, and import that file."
                    )
                    else -> withContext(Dispatchers.Default) {
                        val existing = tradeRepository.getAllTrades(userId).first()
                        when (val result = TradeCsvImporter.import(decode(bytes), userId, existing)) {
                            is CsvImportResult.Ready -> ImportUiState.Preview(result)
                            is CsvImportResult.Unreadable -> ImportUiState.Problem(result.reason)
                        }
                    }
                }
            } catch (e: Exception) {
                Timber.w(e, "Import failed")
                ImportUiState.Problem("Couldn't open this file.")
            }
        }
    }

    fun confirm() {
        val preview = _uiState.value as? ImportUiState.Preview ?: return
        _uiState.value = ImportUiState.Working
        viewModelScope.launch {
            _uiState.value = when (val saved = tradeRepository.addTrades(preview.result.trades)) {
                is Result.Success -> ImportUiState.Done(saved.data)
                is Result.Error -> ImportUiState.Problem(saved.message)
                Result.Loading -> ImportUiState.Working
            }
        }
    }

    fun startOver() {
        _uiState.value = ImportUiState.Start
    }

    /** `null` when the file is bigger than any real tradebook, so a wrong pick can't exhaust memory. */
    private fun readLimited(uri: Uri): ByteArray? {
        context.contentResolver.openInputStream(uri)!!.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) return out.toByteArray()
                out.write(buffer, 0, n)
                if (out.size() > MAX_BYTES) return null
            }
        }
    }

    /** .xlsx files are zip archives ("PK") and old .xls files start with D0 CF. */
    private fun isSpreadsheet(bytes: ByteArray): Boolean {
        if (bytes.size < 2) return false
        val a = bytes[0].toInt() and 0xFF
        val b = bytes[1].toInt() and 0xFF
        return (a == 0x50 && b == 0x4B) || (a == 0xD0 && b == 0xCF)
    }

    /** UTF-8 when it is valid UTF-8, UTF-16 when marked (MetaTrader), otherwise Windows Latin. */
    private fun decode(bytes: ByteArray): String {
        if (bytes.size >= 2) {
            val a = bytes[0].toInt() and 0xFF
            val b = bytes[1].toInt() and 0xFF
            if ((a == 0xFF && b == 0xFE) || (a == 0xFE && b == 0xFF)) return String(bytes, Charsets.UTF_16)
        }
        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: java.nio.charset.CharacterCodingException) {
            String(bytes, charset("windows-1252"))
        }
    }

    private companion object {
        const val MAX_BYTES = 15 * 1024 * 1024
    }
}

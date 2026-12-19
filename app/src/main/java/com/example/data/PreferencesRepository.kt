package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.SortOrder
import com.example.model.ThemePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.dataStore by preferencesDataStore(name = "folio_prefs")

data class UserUiPreferences(
    val isGridView: Boolean = true,
    val sortOrder: SortOrder = SortOrder.RECENT,
    val themePreference: ThemePreference = ThemePreference.SYSTEM
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val IS_GRID_VIEW = booleanPreferencesKey("is_grid_view")
        val SORT_ORDER = stringPreferencesKey("sort_order")
        val THEME_PREFERENCE = stringPreferencesKey("theme_preference")
    }

    val preferencesFlow: Flow<UserUiPreferences> = context.dataStore.data
        .catch { err ->
            if (err is IOException) {
                emit(emptyPreferences())
            } else {
                throw err
            }
        }
        .map { prefs ->
            UserUiPreferences(
                isGridView = prefs[Keys.IS_GRID_VIEW] ?: true,
                sortOrder = SortOrder.entries.firstOrNull { it.name == prefs[Keys.SORT_ORDER] }
                    ?: SortOrder.RECENT,
                themePreference = ThemePreference.entries.firstOrNull {
                    it.name == prefs[Keys.THEME_PREFERENCE]
                } ?: ThemePreference.SYSTEM
            )
        }

    suspend fun setGridView(isGrid: Boolean) {
        context.dataStore.edit { it[Keys.IS_GRID_VIEW] = isGrid }
    }

    suspend fun setSortOrder(order: SortOrder) {
        context.dataStore.edit { it[Keys.SORT_ORDER] = order.name }
    }

    suspend fun setThemePreference(theme: ThemePreference) {
        context.dataStore.edit { it[Keys.THEME_PREFERENCE] = theme.name }
    }
}

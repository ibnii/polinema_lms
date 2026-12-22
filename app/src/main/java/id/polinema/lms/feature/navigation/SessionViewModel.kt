package id.polinema.lms.feature.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import id.polinema.lms.AppContainer

/** Induk semua ViewModel milik akun yang sedang masuk; pekerjaannya berhenti saat logout. */
abstract class SessionViewModel(container: AppContainer) : ViewModel(container.sessionScope.newViewModelScope())

/**
 * Menyimpan ViewModel per sesi login. Bertahan saat layar diputar atau tema berganti, dan dibuang
 * seluruhnya saat akun berganti.
 */
class SessionViewModelStore : ViewModel() {
    private var generation = 0
    private var store = ViewModelStore()

    fun ownerFor(value: Int): ViewModelStoreOwner {
        if (value != generation) {
            generation = value
            store.clear()
            store = ViewModelStore()
        }
        val current = store
        return object : ViewModelStoreOwner {
            override val viewModelStore = current
        }
    }

    override fun onCleared() = store.clear()
}

/**
 * ViewModel sesi, dibuat saat layarnya pertama kali membutuhkannya.
 *
 * @param key untuk layar yang punya banyak isi, mis. satu ViewModel per tugas.
 */
@Composable
inline fun <reified VM : ViewModel> sessionViewModel(owner: ViewModelStoreOwner, key: String? = null, noinline create: () -> VM): VM {
    val factory = remember(owner) { viewModelFactory { initializer { create() } } }
    return viewModel(viewModelStoreOwner = owner, key = key, factory = factory)
}

package dev.ember

import android.content.Context
import dev.ember.data.EmberRepository
import dev.ember.data.ServerStore
import dev.ember.data.StatusCache

/** 간단한 수동 DI. 위젯·워커·화면이 같은 인스턴스를 쓴다. */
class AppContainer(context: Context) {
    val serverStore = ServerStore(context)
    val repository = EmberRepository(serverStore, StatusCache(context))
}

val Context.container: AppContainer
    get() = (applicationContext as EmberApp).container

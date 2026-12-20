package de.eli.bildercloudsave

import com.microsoft.identity.client.IAccount
import com.microsoft.identity.client.ISingleAccountPublicClientApplication
import java.lang.reflect.Proxy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class AuthManagerTest {
    @Test
    fun accountChangeIsFollowedByAccountLoaded() = runBlocking {
        val account = Proxy.newProxyInstance(
            IAccount::class.java.classLoader,
            arrayOf(IAccount::class.java)
        ) { _, _, _ -> null } as IAccount
        val application = application { callback ->
            callback.onAccountChanged(null, account)
            callback.onAccountLoaded(account)
        }

        assertSame(account, currentAccountIn(application))
    }

    @Test
    fun accountLoadedWithoutChangeCanBeEmpty() = runBlocking {
        val application = application { callback -> callback.onAccountLoaded(null) }

        assertNull(currentAccountIn(application))
    }

    private fun application(
        load: (ISingleAccountPublicClientApplication.CurrentAccountCallback) -> Unit
    ): ISingleAccountPublicClientApplication =
        Proxy.newProxyInstance(
            ISingleAccountPublicClientApplication::class.java.classLoader,
            arrayOf(ISingleAccountPublicClientApplication::class.java)
        ) { _, method, args ->
            check(method.name == "getCurrentAccountAsync")
            load(args[0] as ISingleAccountPublicClientApplication.CurrentAccountCallback)
            null
        } as ISingleAccountPublicClientApplication
}

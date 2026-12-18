package tw.orstudio.cleverline

import org.junit.Assert.*
import org.junit.Test

class ReadTransportResolverTest {
    interface Service {
        fun renamed(sequence: Int, chat: String, message: String)
    }

    interface UnrelatedService {
        fun renamed(sequence: Int, chat: String, message: String)
    }

    class Client : Service {
        override fun renamed(sequence: Int, chat: String, message: String) {}

        fun unrelated(sequence: Int, chat: String, message: String) {}
    }

    private val parameters = arrayOf(Int::class.javaPrimitiveType, String::class.java, String::class.java)

    @Test
    fun acceptsTheResolvedRoleEvenWhenAnotherMethodHasTheSameShape() {
        val client = Client::class.java
        val transport = client.getDeclaredMethod("renamed", *parameters)
        val service = Service::class.java.getDeclaredMethod("renamed", *parameters)
        assertEquals(transport, ReadTransportResolver.checked(client, transport, service))
    }

    @Test
    fun rejectsMethodsWithoutTheResolvedServiceRelationship() {
        val client = Client::class.java
        val transport = client.getDeclaredMethod("renamed", *parameters)
        val wrongService = UnrelatedService::class.java.getDeclaredMethod("renamed", *parameters)
        assertThrows(IllegalStateException::class.java) {
            ReadTransportResolver.checked(client, transport, wrongService)
        }
        val unrelated = client.getDeclaredMethod("unrelated", *parameters)
        val service = Service::class.java.getDeclaredMethod("renamed", *parameters)
        assertThrows(IllegalStateException::class.java) {
            ReadTransportResolver.checked(client, unrelated, service)
        }
    }

    @Test
    fun fullBuildIsRequiredForStructuralAdapters() {
        assertEquals("26.17.0", HostBuild.knownVersion("26.17.0/261700167"))
        assertEquals("26.7.0", HostBuild.knownVersion("26.7.0/260700162"))
        assertNull(HostBuild.knownVersion("26.17.0/261700168"))
        assertNull(HostBuild.knownVersion("26.17.0"))
    }
}

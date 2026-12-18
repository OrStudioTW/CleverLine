package tw.orstudio.cleverline

import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** Shared read-transport contract. No message or account data is cached. */
object ReadTransportResolver {
    internal fun checked(client: Class<*>, transport: Method, service: Method): Method {
        check(transport.declaringClass == client &&
            Modifier.isPublic(transport.modifiers) && !Modifier.isStatic(transport.modifiers) &&
            transport.returnType == Void.TYPE &&
            transport.parameterTypes.contentEquals(arrayOf(Int::class.javaPrimitiveType, String::class.java, String::class.java)))
        check(service.declaringClass.isInterface && service.declaringClass.isAssignableFrom(client) &&
            service.name == transport.name && service.returnType == transport.returnType &&
            service.parameterTypes.contentEquals(transport.parameterTypes)) { "Read transport interface mismatch" }
        return transport
    }
}

package tw.orstudio.cleverline.resolver

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class ResolutionBusTest {
    @Test fun handlesEarlyLateAndDuplicateConsumersExactlyOnce() {
        val bus=ResolutionBus<Int>();val calls=mutableListOf<Int>()
        bus.subscribe("reply","first") {calls.add(it)}
        bus.subscribe("reply","first") {error("Duplicate replaced first subscriber")}
        bus.publish("reply",1)
        bus.subscribe("reply","late") {calls.add(it+1)}
        bus.subscribe("reply","late") {error("Delivered twice")}
        assertEquals(listOf(1,2),calls);assertEquals(1,bus.peek("reply"))
        assertNull(bus.peek("unavailable"))
        assertThrows(IllegalStateException::class.java) {bus.publish("reply",3)}
    }
    @Test fun isolatesCapabilitiesAndConsumerFailures() {
        val failures=AtomicInteger();val bus=ResolutionBus<Int> {failures.incrementAndGet()}
        val delivered=AtomicInteger()
        bus.subscribe("bad","a") {error("Install rejected")}
        bus.subscribe("bad","b") {delivered.addAndGet(it)}
        bus.subscribe("good","a") {delivered.addAndGet(it)}
        bus.publish("bad",2);bus.publish("good",3)
        assertEquals(1,failures.get());assertEquals(5,delivered.get())
    }
    @Test fun racesPublicationAndSubscriptionsWithoutLosingOrRepeatingDelivery() {
        val bus=ResolutionBus<Int>();val count=AtomicInteger();val start=CountDownLatch(1)
        val workers=Executors.newFixedThreadPool(8)
        repeat(100) {id ->workers.submit {start.await();repeat(3) {bus.subscribe("cap","$id") {count.incrementAndGet()}}}}
        workers.submit {start.await();bus.publish("cap",1)}
        start.countDown();workers.shutdown();assertTrue(workers.awaitTermination(10,TimeUnit.SECONDS))
        assertEquals(100,count.get())
    }
}

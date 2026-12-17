package dev.paymentlab;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

/** One Firestore emulator shared by the whole test run; Testcontainers removes it at JVM exit. */
final class FirestoreEmulator {
    private static final GenericContainer<?> CONTAINER = new GenericContainer<>(
            DockerImageName.parse("gcr.io/google.com/cloudsdktool/google-cloud-cli@sha256:e2cd94932b8a7b9694b13be047dc85dbcba21ff5999bed023e937f36b601df2a"))
            .withCommand("gcloud", "emulators", "firestore", "start", "--host-port=0.0.0.0:8080")
            .withExposedPorts(8080)
            .waitingFor(Wait.forLogMessage(".*running.*", 1));

    static {
        CONTAINER.start();
    }

    private FirestoreEmulator() {
    }

    static String host() {
        return CONTAINER.getHost() + ":" + CONTAINER.getMappedPort(8080);
    }
}

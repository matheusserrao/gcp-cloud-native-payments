package dev.paymentlab.config;

import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.FirestoreOptions;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

@Configuration
class FirestoreConfig {

    @Bean(destroyMethod = "close")
    Firestore firestore(AppProperties props) {
        var options = FirestoreOptions.newBuilder().setProjectId(props.projectId());
        if (StringUtils.hasText(props.firestoreEmulator())) {
            options.setEmulatorHost(props.firestoreEmulator());
        }
        return options.build().getService();
    }
}

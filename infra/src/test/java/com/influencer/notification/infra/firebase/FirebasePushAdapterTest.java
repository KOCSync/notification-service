package com.influencer.notification.infra.firebase;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class FirebasePushAdapterTest {

    @Test
    void disabledFlag_boQuaClasspathKeyVaKhongGui() {
        FirebasePushAdapter adapter = new FirebasePushAdapter(
                new FirebaseProperties(false, "not-used"));

        var outcome = adapter.send("fake-token", "Title", "Body",
                Map.of(), UUID.randomUUID());

        assertThat(outcome.status().name()).isEqualTo("SKIPPED");
    }
}

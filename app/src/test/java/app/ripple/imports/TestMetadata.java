package app.ripple.imports;

import androidx.health.connect.client.records.metadata.DataOrigin;
import androidx.health.connect.client.records.metadata.Metadata;
import java.time.Instant;

/** What Health Connect adds to a record. Only Java can make one with an id, because Kotlin sees it is internal. */
final class TestMetadata {
    private TestMetadata() {}

    static Metadata of(String id, String app) {
        return new Metadata(
                Metadata.RECORDING_METHOD_ACTIVELY_RECORDED, id, new DataOrigin(app), Instant.EPOCH, null, 0L, null);
    }
}

package ee.microstack.electricity.persistence.entity;

import ee.microstack.electricity.model.MeasurementPointData;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "measurement_point")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MeasurementPointEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "eic", nullable = false, unique = true, length = 64)
    private String eic;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "location", nullable = false)
    private String location;

    public MeasurementPointData toModel() {
        return new MeasurementPointData(id, eic, name, location);
    }
}

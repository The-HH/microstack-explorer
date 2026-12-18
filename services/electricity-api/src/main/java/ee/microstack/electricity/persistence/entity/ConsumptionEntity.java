package ee.microstack.electricity.persistence.entity;

import ee.microstack.electricity.model.DailyConsumption;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "consumption")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ConsumptionEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "eic", nullable = false, length = 64)
    private String eic;

    @Column(name = "consumption_date", nullable = false)
    private LocalDate consumptionDate;

    @Column(name = "h01", nullable = false)
    private Double h01;

    @Column(name = "h02", nullable = false)
    private Double h02;

    @Column(name = "h03", nullable = false)
    private Double h03;

    @Column(name = "h04", nullable = false)
    private Double h04;

    @Column(name = "h05", nullable = false)
    private Double h05;

    @Column(name = "h06", nullable = false)
    private Double h06;

    @Column(name = "h07", nullable = false)
    private Double h07;

    @Column(name = "h08", nullable = false)
    private Double h08;

    @Column(name = "h09", nullable = false)
    private Double h09;

    @Column(name = "h10", nullable = false)
    private Double h10;

    @Column(name = "h11", nullable = false)
    private Double h11;

    @Column(name = "h12", nullable = false)
    private Double h12;

    @Column(name = "h13", nullable = false)
    private Double h13;

    @Column(name = "h14", nullable = false)
    private Double h14;

    @Column(name = "h15", nullable = false)
    private Double h15;

    @Column(name = "h16", nullable = false)
    private Double h16;

    @Column(name = "h17", nullable = false)
    private Double h17;

    @Column(name = "h18", nullable = false)
    private Double h18;

    @Column(name = "h19", nullable = false)
    private Double h19;

    @Column(name = "h20", nullable = false)
    private Double h20;

    @Column(name = "h21", nullable = false)
    private Double h21;

    @Column(name = "h22", nullable = false)
    private Double h22;

    @Column(name = "h23", nullable = false)
    private Double h23;

    @Column(name = "h24", nullable = false)
    private Double h24;

    @Column(name = "total", nullable = false)
    private Double total;

    public DailyConsumption toModel() {
        return new DailyConsumption(
                consumptionDate,
                List.of(
                                h01, h02, h03, h04, h05, h06, h07, h08, h09, h10, h11, h12, h13,
                                h14, h15, h16, h17, h18, h19, h20, h21, h22, h23, h24)
                        .stream()
                        .map(BigDecimal::valueOf)
                        .toList(),
                BigDecimal.valueOf(total));
    }
}

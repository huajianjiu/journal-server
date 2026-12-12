package com.uuorb.journal.controller.vo;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TravelVO {

    private Integer id;
    private String type;
    private String status;

    @JsonProperty("index_order")
    private Integer indexOrder;

    private TransportVO transport;
    private DepartureVO departure;
    private ArrivalVO arrival;
    private FinanceVO finance;
    private MetaVO meta;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TransportVO {
        private String number;
        private String duration;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DepartureVO {
        private String city;

        @JsonProperty("station_airport")
        private String stationAirport;

        private String time;
        private String date;

        @JsonProperty("gate_platform")
        private String gatePlatform;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ArrivalVO {
        private String city;

        @JsonProperty("station_airport")
        private String stationAirport;

        private String time;

        @JsonProperty("day_diff")
        private Integer dayDiff;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class FinanceVO {
        @JsonProperty("seat_class")
        private String seatClass;

        @JsonProperty("seat_detail")
        private String seatDetail;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MetaVO {
        private String remark;
    }
}

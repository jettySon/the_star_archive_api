package dev.stararchive.api.application.chart;

import dev.stararchive.api.application.chart.ChartPreviewService.TimePrecision;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

public record BirthInput(LocalDate date, ZoneId zone, LocalTime time, ZoneOffset offset, TimePrecision precision) {}

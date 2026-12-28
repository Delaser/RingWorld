package dev.ringworld.client.chart;

/** Pending block edits retain both a block key and a player correction in the old chart. */
public interface ChartPrediction {
    boolean ringworld$pendingEdits();
}

package dev.ringworld.client.chart;

/** A false result defers the entire translation until a later client tick. */
public interface ChartLighting {
    boolean ringworld$prepareLighting();
}

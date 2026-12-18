package com.platform.uop.collector.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public class CollectorDefinition {
    @JsonProperty("id")
    private String id;
    
    @JsonProperty("displayName")
    private String displayName;
    
    @JsonProperty("validationNote")
    private String validationNote;
    
    @JsonProperty("metrics")
    private List<MetricDefinition> metrics;
    
    @JsonProperty("config")
    private List<ConfigDefinition> config;

    // Getters and setters
    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    
    public String getValidationNote() { return validationNote; }
    public void setValidationNote(String validationNote) { this.validationNote = validationNote; }
    
    public List<MetricDefinition> getMetrics() { return metrics; }
    public void setMetrics(List<MetricDefinition> metrics) { this.metrics = metrics; }
    
    public List<ConfigDefinition> getConfig() { return config; }
    public void setConfig(List<ConfigDefinition> config) { this.config = config; }
}
package com.platform.uop.collector.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public class MetricDefinition {
    @JsonProperty("name")
    private String name;
    
    @JsonProperty("type")
    private String type;
    
    @JsonProperty("valueType")
    private String valueType;
    
    @JsonProperty("unit")
    private String unit;
    
    @JsonProperty("demandedContext")
    private String demandedContext;
    
    @JsonProperty("groupByOptions")
    private List<String> groupByOptions;
    
    @JsonProperty("defaultGroupBy")
    private String defaultGroupBy;

    // Getters and setters
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    
    public String getValueType() { return valueType; }
    public void setValueType(String valueType) { this.valueType = valueType; }
    
    public String getUnit() { return unit; }
    public void setUnit(String unit) { this.unit = unit; }
    
    public String getDemandedContext() { return demandedContext; }
    public void setDemandedContext(String demandedContext) { this.demandedContext = demandedContext; }
    
    public List<String> getGroupByOptions() { return groupByOptions; }
    public void setGroupByOptions(List<String> groupByOptions) { this.groupByOptions = groupByOptions; }
    
    public String getDefaultGroupBy() { return defaultGroupBy; }
    public void setDefaultGroupBy(String defaultGroupBy) { this.defaultGroupBy = defaultGroupBy; }
}
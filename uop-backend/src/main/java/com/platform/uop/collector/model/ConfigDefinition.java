package com.platform.uop.collector.model;

import com.fasterxml.jackson.annotation.JsonProperty;

public class ConfigDefinition {
    @JsonProperty("key")
    private String key;
    
    @JsonProperty("type")
    private String type;
    
    @JsonProperty("description")
    private String description;
    
    @JsonProperty("default")
    private String defaultValue;
    
    @JsonProperty("required")
    private boolean required;

    // Getters and setters
    public String getKey() { return key; }
    public void setKey(String key) { this.key = key; }
    
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    
    public String getDefault() { return defaultValue; }
    public void setDefault(String defaultValue) { this.defaultValue = defaultValue; }
    
    public boolean isRequired() { return required; }
    public void setRequired(boolean required) { this.required = required; }
}
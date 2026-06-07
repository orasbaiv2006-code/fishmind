package com.kursova.fishingknowledge.web;

public class AddNoteForm {

    private String id;
    private String title;
    private String type = "guide";
    private String content;
    private String latitude;
    private String longitude;
    private String fishSpecies;
    private String uploadedImageUrl;
    private String knotName;
    private String knotVideoUrl;
    private String knotImageUrl;
    private String knotDescription;

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public String getLatitude() {
        return latitude;
    }

    public void setLatitude(String latitude) {
        this.latitude = latitude;
    }

    public String getLongitude() {
        return longitude;
    }

    public void setLongitude(String longitude) {
        this.longitude = longitude;
    }

    public String getFishSpecies() {
        return fishSpecies;
    }

    public void setFishSpecies(String fishSpecies) {
        this.fishSpecies = fishSpecies;
    }

    public String getUploadedImageUrl() {
        return uploadedImageUrl;
    }

    public void setUploadedImageUrl(String uploadedImageUrl) {
        this.uploadedImageUrl = uploadedImageUrl;
    }

    public String getKnotName() {
        return knotName;
    }

    public void setKnotName(String knotName) {
        this.knotName = knotName;
    }

    public String getKnotVideoUrl() {
        return knotVideoUrl;
    }

    public void setKnotVideoUrl(String knotVideoUrl) {
        this.knotVideoUrl = knotVideoUrl;
    }

    public String getKnotImageUrl() {
        return knotImageUrl;
    }

    public void setKnotImageUrl(String knotImageUrl) {
        this.knotImageUrl = knotImageUrl;
    }

    public String getKnotDescription() {
        return knotDescription;
    }

    public void setKnotDescription(String knotDescription) {
        this.knotDescription = knotDescription;
    }

    public boolean isKnotGuide() {
        return "knot-guide".equals(type);
    }

    public boolean isSpot() {
        return "spot".equals(type);
    }

    public String searchTitle() {
        return isKnotGuide() ? knotName : title;
    }
}

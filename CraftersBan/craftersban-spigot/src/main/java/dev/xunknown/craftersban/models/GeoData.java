package dev.xunknown.craftersban.models;

public class GeoData {
    private final String countryName;
    private final String countryCode;
    private final String city;
    private final String region;
    private final String isp;
    private final String timezone;
    private final boolean proxy;
    private String asn;
    private String organization;

    public GeoData(String countryName, String countryCode, String city, String region, String isp, String timezone, boolean proxy) {
        this.countryName = countryName;
        this.countryCode = countryCode;
        this.city = city;
        this.region = region;
        this.isp = isp;
        this.timezone = timezone;
        this.proxy = proxy;
    }

    public String getCountryName() {
        return countryName;
    }
    
    public String getCountry() {
        return countryName;
    }

    public String getCountryCode() {
        return countryCode;
    }

    public String getCity() {
        return city;
    }

    public String getRegion() {
        return region;
    }

    public String getIsp() {
        return isp;
    }

    public String getTimezone() {
        return timezone;
    }

    public boolean isProxy() {
        return proxy;
    }
    
    public String getAsn() {
        return asn;
    }
    
    public void setAsn(String asn) {
        this.asn = asn;
    }
    
    public String getOrganization() {
        return organization;
    }
    
    public void setOrganization(String organization) {
        this.organization = organization;
    }
}

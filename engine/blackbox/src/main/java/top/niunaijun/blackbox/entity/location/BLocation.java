// Modified by MultiSpace contributors (yyhh604); see MODIFIED_FILES.md.
package top.niunaijun.blackbox.entity.location;

import android.location.Location;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Parcel;
import android.os.Parcelable;


public class BLocation implements Parcelable {

    private double mLatitude = 0.0;
    private double mLongitude = 0.0;
    private double mAltitude = 0.0f;
    private float mSpeed = 0.0f;
    private float mBearing = 0.0f;
    private float mAccuracy = 0.0f;





    @Override
    public int describeContents() {
        return 0;
    }

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        dest.writeDouble(this.mLatitude);
        dest.writeDouble(this.mLongitude);
        dest.writeDouble(this.mAltitude);
        dest.writeFloat(this.mSpeed);
        dest.writeFloat(this.mBearing);
        dest.writeFloat(this.mAccuracy);
    }

    public double getLatitude() {
        return mLatitude;
    }

    public double getLongitude() {
        return mLongitude;
    }

    public float getAccuracy() {
        return mAccuracy;
    }

    public BLocation() {
    }

    public BLocation(double latitude, double mLongitude) {
        this.mLatitude = latitude;
        this.mLongitude = mLongitude;
    }

    public void setAltitude(double altitude) {
        this.mAltitude = altitude;
    }

    public void setSpeed(float speed) {
        this.mSpeed = speed;
    }

    public void setBearing(float bearing) {
        this.mBearing = bearing;
    }

    public void setAccuracy(float accuracy) {
        this.mAccuracy = accuracy;
    }

    public BLocation(Parcel in) {
        this.mLatitude = in.readDouble();
        this.mLongitude = in.readDouble();
        this.mAltitude = in.readDouble();
        this.mSpeed = in.readFloat();
        this.mBearing = in.readFloat();
        this.mAccuracy = in.readFloat();
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof BLocation)) return false;
        BLocation value = (BLocation) other;
        return Double.compare(mLatitude, value.mLatitude) == 0
                && Double.compare(mLongitude, value.mLongitude) == 0
                && Double.compare(mAltitude, value.mAltitude) == 0
                && Float.compare(mSpeed, value.mSpeed) == 0
                && Float.compare(mBearing, value.mBearing) == 0
                && Float.compare(mAccuracy, value.mAccuracy) == 0;
    }

    @Override
    public int hashCode() {
        int result = Double.hashCode(mLatitude);
        result = 31 * result + Double.hashCode(mLongitude);
        result = 31 * result + Double.hashCode(mAltitude);
        result = 31 * result + Float.hashCode(mSpeed);
        result = 31 * result + Float.hashCode(mBearing);
        result = 31 * result + Float.hashCode(mAccuracy);
        return result;
    }

    public boolean isEmpty() {
        return mLatitude == 0 && mLongitude == 0;
    }

    public static final Parcelable.Creator<BLocation> CREATOR = new Parcelable.Creator<BLocation>() {
        @Override
        public BLocation createFromParcel(Parcel source) {
            return new BLocation(source);
        }

        @Override
        public BLocation[] newArray(int size) {
            return new BLocation[size];
        }
    };

    @Override
    public String toString() {
        return "BLocation{" +
                "latitude: " + mLatitude +
                ", longitude: " + mLongitude +
                ", altitude: " + mAltitude +
                ", speed: " + mSpeed +
                ", bearing: " + mBearing +
                ", accuracy: " + mAccuracy +
                '}';
    }

    public Location convert2SystemLocation() {
        Location location = new Location(LocationManager.GPS_PROVIDER);
        location.setLatitude(mLatitude);
        location.setLongitude(mLongitude);
        location.setAltitude(mAltitude);
        location.setSpeed(mSpeed);
        location.setBearing(mBearing);
        location.setAccuracy(Float.isFinite(mAccuracy) && mAccuracy > 0f ? mAccuracy : 40f);
        location.setTime(System.currentTimeMillis());
        location.setElapsedRealtimeNanos(android.os.SystemClock.elapsedRealtimeNanos());
        Bundle extraBundle = new Bundle();
        
        int satelliteCount = 10;
        extraBundle.putInt("satellites", satelliteCount);
        extraBundle.putInt("satellitesvalue", satelliteCount);
        location.setExtras(extraBundle);
        return location;
    }
}

package com.nano.sensormonitor;

import androidx.appcompat.app.AppCompatActivity;
import androidx.collection.CircularArray;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import com.opencsv.CSVWriter;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.Timer;
import java.util.TimerTask;

public class MainActivity extends AppCompatActivity {
    private SensorManager mSensorManager;
    private Sensor mAccelerometer;
    private Sensor mGyroscope;
    private Sensor mGravity;
    private SensorMonitor mSensorMonitor;
    private PowerManager.WakeLock mWakeLock;

    private static final int PERMISSION_REQUEST_CODE = 1;

    private boolean mIsMonitoring = false;

    private int currentSelectedCategory = 0;
    //private ArrayList<String[]> accelData = new ArrayList<>();
    //private ArrayList<String[]> gyroData = new ArrayList<>();
    //private ArrayList<String[]> gravityData = new ArrayList<>();
    private CircularArray<Object[]> accelData = new CircularArray(3000);
    private CircularArray<Object[]> gyroData = new CircularArray(3000);
    private CircularArray<Object[]> gravityData = new CircularArray(3000);
    private Deque<Object[]> buffers = new ArrayDeque<>();

    private long startTimestamp = 0;
    private long stopTimestamp = 0;

    Handler preprocessorHandler = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        if (checkPermission())
        {
            // Code for above or equal 23 API Oriented Device
            // Your Permission granted already .Do next code
        } else {
            requestPermission(); // Code for permission
        }

        mSensorMonitor = new SensorMonitor(new WeakReference<MainActivity>(this));

        mSensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        mAccelerometer = mSensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION);
        mGyroscope = mSensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
        mGravity = mSensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY);

        Button buttonToggle = (Button)findViewById(R.id.controlButton);
        buttonToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                mIsMonitoring = !mIsMonitoring;
                if (mIsMonitoring) {
                    startSensing();
                } else {
                    stopSensing();
                }
            }
        });

        PowerManager powerManager = (PowerManager) getSystemService(POWER_SERVICE);
        PowerManager.WakeLock mWakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,
                "MyApp::MyWakelockTag");
//        mWakeLock.acquire();  // place this where you want to acquire a wakelock
//        mWakeLock.release();  // place this where you want to release a wakelock
    }

    @Override
    protected void onStart() {
        super.onStart();
//        mSensorManager.registerListener(this, mAccelerometer, SensorManager.SENSOR_DELAY_FASTEST);
        Log.d(TAG(), "onStart");
    }

    @Override
    protected void onStop() {
        super.onStop();
//        mSensorManager.unregisterListener(mSensorMonitor, mAccelerometer);
        Log.d(TAG(), "onStop");
    }

    public void startSensing(){
        startTimestamp = SystemClock.elapsedRealtimeNanos() / 1000L;
        mSensorManager.registerListener(mSensorMonitor, mAccelerometer, 10000, mSensorMonitor.getWorkerHandler());
        mSensorManager.registerListener(mSensorMonitor, mGyroscope, 10000, mSensorMonitor.getWorkerHandler());
        mSensorManager.registerListener(mSensorMonitor, mGravity, 10000, mSensorMonitor.getWorkerHandler());

        Timer timer = new Timer();
        TimerTask timerTask = new TimerTask() {
            @Override
            public void run() {
                ((TextView)findViewById(R.id.textPredictedCategory)).setText(String.format("%d", startTimestamp));

                Object[] res = new Object[3];

                ArrayList<Object[]> res1 = new ArrayList<>();

                while(true){
                    if (accelData.isEmpty()){
                        break;
                    }

                    Object[] e = accelData.getFirst();
                    long ts = (long) e[0];

                    if(ts > startTimestamp + 2500000L){
                        break;
                    }
                    else{
                        res1.add(e);
                        accelData.popFirst();
                    }
                }

                ArrayList<Object[]> res2 = new ArrayList<>();
                while(true){
                    if (gyroData.isEmpty()){
                        break;
                    }

                    Object[] e = gyroData.getFirst();
                    long ts = (long) e[0];

                    if(ts > startTimestamp + 2500000L){
                        break;
                    }
                    else{
                        res2.add(e);
                        gyroData.popFirst();
                    }
                }

                ArrayList<Object[]> res3 = new ArrayList<>();
                while(true){
                    if (gravityData.isEmpty()){
                        break;
                    }

                    Object[] e = gravityData.getFirst();
                    long ts = (long) e[0];

                    if(ts > startTimestamp + 2500000L){
                        break;
                    }
                    else{
                        res3.add(e);
                        gravityData.popFirst();
                    }
                }

                if(res1.isEmpty() || res2.isEmpty() || res3.isEmpty()){
                    Log.d(TAG(), "Data not available this time");
                }
                else{
                    res[0] = res1;
                    res[1] = res2;
                    res[2] = res3;

                    buffers.addLast(res);
                }

                startTimestamp = SystemClock.elapsedRealtimeNanos() / 1000L;
            }
        };
        timer.schedule(timerTask, 0, 2500);

        Log.d(TAG(), "Starting sensor monitoring from " + startTimestamp);
    }

    public void stopSensing(){
        stopTimestamp = SystemClock.elapsedRealtimeNanos() / 1000L;
        mSensorManager.unregisterListener(mSensorMonitor, mAccelerometer);
        mSensorManager.unregisterListener(mSensorMonitor, mGyroscope);
        mSensorManager.unregisterListener(mSensorMonitor, mGravity);
        Log.d(TAG(), "Stopping sensor monitoring at " + stopTimestamp);

        accelData.clear();
        gyroData.clear();
        gravityData.clear();
    }

    public void runPrediction(){
        ((TextView)findViewById(R.id.textPredictedCategory)).setText("PredictionReady");
    }

    public void updateAccelUI(long timestamp /* millisecond */, float[] values, float freq){
        ((TextView)findViewById(R.id.textAccelX)).setText(String.format("%.3f", values[0]));
        ((TextView)findViewById(R.id.textAccelY)).setText(String.format("%.3f", values[1]));
        ((TextView)findViewById(R.id.textAccelZ)).setText(String.format("%.3f", values[2]));
        ((TextView)findViewById(R.id.textTimestampAccel)).setText(String.format("%d", timestamp));
        ((TextView)findViewById(R.id.textSampleRateAccel)).setText(String.format("%.2f", freq));

        Object[] temp = new Object[4];
        temp[0] = new Long(timestamp);
        temp[1] = new Float(values[0]);
        temp[2] = new Float(values[1]);
        temp[3] = new Float(values[2]);

        accelData.addLast(temp);
    }

    public void updateGyroUI(long timestamp /* millisecond */, float[] values, float freq){
        ((TextView)findViewById(R.id.textGyroX)).setText(String.format("%.3f", values[0]));
        ((TextView)findViewById(R.id.textGyroY)).setText(String.format("%.3f", values[1]));
        ((TextView)findViewById(R.id.textGyroZ)).setText(String.format("%.3f", values[2]));
        ((TextView)findViewById(R.id.textTimestampGyro)).setText(String.format("%d", timestamp));
        ((TextView)findViewById(R.id.textSampleRateGyro)).setText(String.format("%.2f", freq));

        Object[] temp = new Object[4];
        temp[0] = new Long(timestamp);
        temp[1] = new Float(values[0]);
        temp[2] = new Float(values[1]);
        temp[3] = new Float(values[2]);

        gyroData.addLast(temp);
    }

    public void updateGravityUI(long timestamp /* millisecond */, float[] values, float freq){
        ((TextView)findViewById(R.id.textGravityX)).setText(String.format("%.3f", values[0]));
        ((TextView)findViewById(R.id.textGravityY)).setText(String.format("%.3f", values[1]));
        ((TextView)findViewById(R.id.textGravityZ)).setText(String.format("%.3f", values[2]));
        ((TextView)findViewById(R.id.textTimestampGravity)).setText(String.format("%d", timestamp));
        ((TextView)findViewById(R.id.textSampleRateGravity)).setText(String.format("%.2f", freq));

        Object[] temp = new Object[4];
        temp[0] = new Long(timestamp);
        temp[1] = new Float(values[0]);
        temp[2] = new Float(values[1]);
        temp[3] = new Float(values[2]);

        gravityData.addLast(temp);
    }

    static public String TAG(){
        return MainActivity.class.getName() + " " + Thread.currentThread().getName();
    }

    private boolean checkPermission() {
        int result = ContextCompat.checkSelfPermission(this, android.Manifest.permission.WRITE_EXTERNAL_STORAGE);
        if (result == PackageManager.PERMISSION_GRANTED) {
            return true;
        } else {
            return false;
        }
    }

    private void requestPermission() {

        if (ActivityCompat.shouldShowRequestPermissionRationale(this, android.Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
            ActivityCompat.requestPermissions(this, new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, PERMISSION_REQUEST_CODE);

        } else {
            Toast.makeText(this, "Write External Storage permission allows us to do store images. Please allow this permission in App Settings.", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String permissions[], int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        switch (requestCode) {
            case PERMISSION_REQUEST_CODE:
                if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                    Log.e("value", "Permission Granted, Now you can use local drive .");
                } else {
                    Log.e("value", "Permission Denied, You cannot use local drive .");
                }
                break;
        }
    }
}
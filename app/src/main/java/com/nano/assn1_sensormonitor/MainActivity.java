package com.nano.assn1_sensormonitor;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.os.Bundle;
import android.os.Environment;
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
import java.util.ArrayList;
import java.util.Iterator;

public class MainActivity extends AppCompatActivity {
    private SensorManager mSensorManager;
    private Sensor mAccelerometer;
    private Sensor mGyroscope;
    private Sensor mGravity;
    private SensorMonitor mSensorMonitor;
    private PowerManager.WakeLock mWakeLock;

    private static final int PERMISSION_REQUEST_CODE = 1;

    private boolean mIsMonitoring = false;
    private boolean mIsPause = false;

    private int currentSelectedCategory = 0;
    private ArrayList<String[]> accelData = new ArrayList<>();
    private ArrayList<String[]> gyroData = new ArrayList<>();
    private ArrayList<String[]> gravityData = new ArrayList<>();

    private long startTimestamp = 0;
    private long stopTimestamp = 0;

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

        final Spinner spinner = (Spinner) findViewById(R.id.category);
        ArrayAdapter<CharSequence> adapter = ArrayAdapter.createFromResource(this, R.array.category_array, android.R.layout.simple_spinner_item);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                Toast.makeText(MainActivity.this,"선택된 아이템 : "+spinner.getItemAtPosition(position), Toast.LENGTH_SHORT).show();
                currentSelectedCategory = position;
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {

            }
        });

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
                    mIsPause = false;
                    stopSensing();
                }
            }
        });

        Button pauseResume = (Button)findViewById(R.id.controlButton2);
        pauseResume.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!mIsMonitoring) {
                    Toast.makeText(MainActivity.this,"현재 모니터링이 진행 중이지 않습니다", Toast.LENGTH_SHORT).show();
                    return;
                }

                mIsPause = !mIsPause;
                if (mIsPause) { // pause
                    stopSensing();
                } else { //resume
                    startSensing();
                }
            }
        });

        Button discard = (Button)findViewById(R.id.controlButton3);
        discard.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!mIsMonitoring) {
                    Toast.makeText(MainActivity.this,"현재 모니터링이 진행 중이지 않습니다", Toast.LENGTH_SHORT).show();
                    return;
                }

                mIsMonitoring = false;
                mIsPause = false;

                mSensorManager.unregisterListener(mSensorMonitor, mAccelerometer);
                mSensorManager.unregisterListener(mSensorMonitor, mGyroscope);
                mSensorManager.unregisterListener(mSensorMonitor, mGravity);
                Log.d(TAG(), "Stopping sensor monitoring");

                accelData.clear();
                gyroData.clear();
                gravityData.clear();

                Toast.makeText(MainActivity.this,"진행중인 모니터링이 삭제됩니다", Toast.LENGTH_SHORT).show();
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
        Log.d(TAG(), "Starting sensor monitoring from " + startTimestamp);
    }

    public void stopSensing(){
        stopTimestamp = SystemClock.elapsedRealtimeNanos() / 1000L;
        mSensorManager.unregisterListener(mSensorMonitor, mAccelerometer);
        mSensorManager.unregisterListener(mSensorMonitor, mGyroscope);
        mSensorManager.unregisterListener(mSensorMonitor, mGravity);
        Log.d(TAG(), "Stopping sensor monitoring at " + stopTimestamp);

        if (!mIsMonitoring){
            String path = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS) + "/sensor_data";

            File dir = new File(path);
            if (!dir.exists()){
                boolean result = dir.mkdirs();
                if (result)
                    Toast.makeText(MainActivity.this, "Make directory", Toast.LENGTH_SHORT).show();
                else
                    Toast.makeText(MainActivity.this, "Failed Make directory", Toast.LENGTH_SHORT).show();
                for (int i = 0; i < 7; i++){
                    String pathN = path + "/" + i;
                    File dirN = new File(pathN);
                    dirN.mkdirs();
                }
            }

            String targetPathAccel = path + "/" + currentSelectedCategory+ "/linear.csv";
            String targetPathGyro = path + "/" + currentSelectedCategory+ "/gyro.csv";
            String targetPathGravity = path + "/" + currentSelectedCategory+ "/gravity.csv";

            try{
                File file1 = new File(targetPathAccel);
                if(file1.exists())
                    file1.delete();
                CSVWriter writer1 = new CSVWriter(new FileWriter(targetPathAccel),',','\0', '\0', "\n");
                Iterator<String[]> it1 = accelData.iterator();
                try {
                    while (it1.hasNext()) {
                        String[] s = (String[]) it1.next();
                        Long l = Long.parseLong(s[1]);
                        if (l > stopTimestamp - 5000000L){
                            break;
                        }
                        writer1.writeNext(s);
                    }
                } finally {
                    writer1.close();
                }

                File file2 = new File(targetPathGyro);
                if(file2.exists())
                    file2.delete();
                CSVWriter writer2 = new CSVWriter(new FileWriter(targetPathGyro),',','\0', '\0', "\n");
                Iterator<String[]> it2 = gyroData.iterator();
                try {
                    while (it2.hasNext()) {
                        String[] s = (String[]) it2.next();
                        Long l = Long.parseLong(s[1]);
                        if (l > stopTimestamp - 5000000L){
                            break;
                        }
                        writer2.writeNext(s);
                    }
                } finally {
                    writer2.close();
                }

                File file3 = new File(targetPathGravity);
                if(file3.exists())
                    file3.delete();
                CSVWriter writer3 = new CSVWriter(new FileWriter(targetPathGravity),',','\0', '\0', "\n");
                Iterator<String[]> it3 = gravityData.iterator();
                try {
                    while (it3.hasNext()) {
                        String[] s = (String[]) it3.next();
                        Long l = Long.parseLong(s[1]);
                        if (l > stopTimestamp - 5000000L){
                            break;
                        }
                        writer3.writeNext(s);
                    }
                } finally {
                    writer3.close();
                }

                accelData.clear();
                gyroData.clear();
                gravityData.clear();

                Toast.makeText(MainActivity.this, "Successfully saved!", Toast.LENGTH_SHORT).show();
            }
            catch(IOException ioe){
                ioe.printStackTrace();
                Toast.makeText(MainActivity.this, "Error occured while saving", Toast.LENGTH_SHORT).show();
            }
        }
        else {
            while(true){
                int index = accelData.size() - 1;
                Long l = Long.parseLong(accelData.get(index)[1]);
                if (l > stopTimestamp - 5000000L){
                    accelData.remove(index);
                }
                else
                    break;

                if (index <= 0)
                    break;
            }

            while(true){
                int index = gyroData.size() - 1;
                Long l = Long.parseLong(gyroData.get(index)[1]);
                if (l > stopTimestamp - 5000000L){
                    gyroData.remove(index);
                }
                else
                    break;

                if (index <= 0)
                    break;
            }

            while(true){
                int index = gravityData.size() - 1;
                Long l = Long.parseLong(gravityData.get(index)[1]);
                if (l > stopTimestamp - 5000000L){
                    gravityData.remove(index);
                }
                else
                    break;

                if (index <= 0)
                    break;
            }
        }
    }

    public void updateAccelUI(long timestamp /* millisecond */, float[] values, float freq){
        ((TextView)findViewById(R.id.textAccelX)).setText(String.format("%.3f", values[0]));
        ((TextView)findViewById(R.id.textAccelY)).setText(String.format("%.3f", values[1]));
        ((TextView)findViewById(R.id.textAccelZ)).setText(String.format("%.3f", values[2]));
        ((TextView)findViewById(R.id.textTimestampAccel)).setText(String.format("%d", timestamp));
        ((TextView)findViewById(R.id.textSampleRateAccel)).setText(String.format("%.2f", freq));

        if (timestamp <= startTimestamp + 5000000L ){
            return;
        }

        String targetString = String.format("%d,%d,%.9e,%.9e,%.9e", currentSelectedCategory, timestamp, values[0], values[1], values[2]);
        String[] ary = targetString.split(",");
        accelData.add(ary);
    }

    public void updateGyroUI(long timestamp /* millisecond */, float[] values, float freq){
        ((TextView)findViewById(R.id.textGyroX)).setText(String.format("%.3f", values[0]));
        ((TextView)findViewById(R.id.textGyroY)).setText(String.format("%.3f", values[1]));
        ((TextView)findViewById(R.id.textGyroZ)).setText(String.format("%.3f", values[2]));
        ((TextView)findViewById(R.id.textTimestampGyro)).setText(String.format("%d", timestamp));
        ((TextView)findViewById(R.id.textSampleRateGyro)).setText(String.format("%.2f", freq));

        if (timestamp <= startTimestamp + 5000000L ){
            return;
        }

        String targetString = String.format("%d,%d,%.9e,%.9e,%.9e", currentSelectedCategory, timestamp, values[0], values[1], values[2]);
        String[] ary = targetString.split(",");
        gyroData.add(ary);
    }

    public void updateGravityUI(long timestamp /* millisecond */, float[] values, float freq){
        ((TextView)findViewById(R.id.textGravityX)).setText(String.format("%.3f", values[0]));
        ((TextView)findViewById(R.id.textGravityY)).setText(String.format("%.3f", values[1]));
        ((TextView)findViewById(R.id.textGravityZ)).setText(String.format("%.3f", values[2]));
        ((TextView)findViewById(R.id.textTimestampGravity)).setText(String.format("%d", timestamp));
        ((TextView)findViewById(R.id.textSampleRateGravity)).setText(String.format("%.2f", freq));

        if (timestamp <= startTimestamp + 5000000L ){
            return;
        }

        String targetString = String.format("%d,%d,%.9e,%.9e,%.9e", currentSelectedCategory, timestamp, values[0], values[1], values[2]);
        String[] ary = targetString.split(",");
        gravityData.add(ary);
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
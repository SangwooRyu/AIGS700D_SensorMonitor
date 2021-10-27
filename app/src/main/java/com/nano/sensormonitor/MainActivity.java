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

import com.android.volley.Request;
import com.android.volley.RequestQueue;
import com.android.volley.Response;
import com.android.volley.VolleyError;
import com.android.volley.toolbox.StringRequest;
import com.android.volley.toolbox.Volley;
import com.opencsv.CSVWriter;

import org.apache.commons.math3.stat.correlation.PearsonsCorrelation;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.lang.ref.WeakReference;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Timer;
import java.util.TimerTask;

import libsvm.svm;
import libsvm.svm_node;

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
    long p_startTimestamp = 0;
    long pp_startTimestamp = 0;

    private long window_size = 1100000L; //in micro second
    private long chunk_size = window_size / 2; //in micro second

    Handler mHandler = null;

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

        mHandler = new Handler();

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
        p_startTimestamp = startTimestamp;
        pp_startTimestamp = p_startTimestamp;
        mSensorManager.registerListener(mSensorMonitor, mAccelerometer, 10000, mSensorMonitor.getWorkerHandler());
        mSensorManager.registerListener(mSensorMonitor, mGyroscope, 10000, mSensorMonitor.getWorkerHandler());
        mSensorManager.registerListener(mSensorMonitor, mGravity, 10000, mSensorMonitor.getWorkerHandler());

        Timer timer = new Timer();
        TimerTask timerTask = new TimerTask() {
            @Override
            public void run() {
                //((TextView)findViewById(R.id.textPredictedCategory)).setText(String.format("%d", startTimestamp));

                Object[] res = new Object[3];

                ArrayList<Object[]> res1 = new ArrayList<>();

                while(true){
                    if (accelData.isEmpty()){
                        break;
                    }

                    Object[] e = accelData.getFirst();
                    long ts = (long) e[0];

                    if(ts > startTimestamp + chunk_size){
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

                    if(ts > startTimestamp + chunk_size){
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

                    if(ts > startTimestamp + chunk_size){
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
                pp_startTimestamp = p_startTimestamp;
                p_startTimestamp = startTimestamp;
                startTimestamp = SystemClock.elapsedRealtimeNanos() / 1000L;

                if(buffers.size() >= 2){
                    final Object[] o1 = buffers.removeFirst();
                    final Object[] o2 = buffers.getFirst();

                    Thread th = new Thread(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                Log.d(TAG(), "Running new thread");
                                runPrediction(o1, o2, pp_startTimestamp);
                            } catch (IOException e) {
                                e.printStackTrace();
                            }
                        }
                    });
                    th.start();
                }
            }
        };
        timer.schedule(timerTask, 0, chunk_size / 1000);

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

    public void runPrediction(Object[] o1, Object[] o2, long startTimestamp) throws IOException {
        // Here open thread and run libsvm
        int lin_size = ((ArrayList<Object[]>)o1[0]).size() + ((ArrayList<Object[]>)o2[0]).size();
        int gyro_size = ((ArrayList<Object[]>)o1[1]).size() + ((ArrayList<Object[]>)o2[1]).size();
        int gravity_size = ((ArrayList<Object[]>)o1[2]).size() + ((ArrayList<Object[]>)o2[2]).size();

        double[] lin_x = new double[lin_size];
        double[] lin_y = new double[lin_size];
        double[] lin_z = new double[lin_size];

        double[] gyro_x = new double[gyro_size];
        double[] gyro_y = new double[gyro_size];
        double[] gyro_z = new double[gyro_size];

        double[] gravity_x = new double[gravity_size];
        double[] gravity_y = new double[gravity_size];
        double[] gravity_z = new double[gravity_size];

        for(int i = 0; i < lin_size; i++){
            int bound = ((ArrayList<Object[]>)o1[0]).size();
            if (i < bound){
                lin_x[i] = (double) (((ArrayList<Object[]>) o1[0]).get(i))[1];
                lin_y[i] = (double) (((ArrayList<Object[]>) o1[0]).get(i))[2];
                lin_z[i] = (double) (((ArrayList<Object[]>) o1[0]).get(i))[3];
            }
            else {
                lin_x[i] = (double) (((ArrayList<Object[]>) o2[0]).get(i - bound))[1];
                lin_y[i] = (double) (((ArrayList<Object[]>) o2[0]).get(i - bound))[2];
                lin_z[i] = (double) (((ArrayList<Object[]>) o2[0]).get(i - bound))[3];
            }
        }

        for(int i = 0; i < gyro_size; i++){
            int bound = ((ArrayList<Object[]>)o1[1]).size();
            if (i < bound){
                gyro_x[i] = (double) (((ArrayList<Object[]>) o1[1]).get(i))[1];
                gyro_y[i] = (double) (((ArrayList<Object[]>) o1[1]).get(i))[2];
                gyro_z[i] = (double) (((ArrayList<Object[]>) o1[1]).get(i))[3];
            }
            else {
                gyro_x[i] = (double) (((ArrayList<Object[]>) o2[1]).get(i - bound))[1];
                gyro_y[i] = (double) (((ArrayList<Object[]>) o2[1]).get(i - bound))[2];
                gyro_z[i] = (double) (((ArrayList<Object[]>) o2[1]).get(i - bound))[3];
            }
        }

        for(int i = 0; i < gravity_size; i++){
            int bound = ((ArrayList<Object[]>)o1[2]).size();
            if (i < bound){
                gravity_x[i] = (double) (((ArrayList<Object[]>) o1[2]).get(i))[1];
                gravity_y[i] = (double) (((ArrayList<Object[]>) o1[2]).get(i))[2];
                gravity_z[i] = (double) (((ArrayList<Object[]>) o1[2]).get(i))[3];
            }
            else {
                gravity_x[i] = (double) (((ArrayList<Object[]>) o2[2]).get(i - bound))[1];
                gravity_y[i] = (double) (((ArrayList<Object[]>) o2[2]).get(i - bound))[2];
                gravity_z[i] = (double) (((ArrayList<Object[]>) o2[2]).get(i - bound))[3];
            }
        }

        double[] feature_vector = new double[36];
        for(int i = 0; i < 3; i++){
            double[] r1 = null, r2 = null, r3 = null;
            if (i == 0){
                r1 = calculateFeatures(lin_x);
                r2 = calculateFeatures(lin_y);
                r3 = calculateFeatures(lin_z);
            }
            if (i == 1){
                r1 = calculateFeatures(gyro_x);
                r2 = calculateFeatures(gyro_y);
                r3 = calculateFeatures(gyro_z);
            }
            if (i == 2){
                r1 = calculateFeatures(gravity_x);
                r2 = calculateFeatures(gravity_y);
                r3 = calculateFeatures(gravity_z);
            }

            feature_vector[i * 12 + 0] = r1[0];
            feature_vector[i * 12 + 1] = r1[1];
            feature_vector[i * 12 + 2] = r1[2];

            feature_vector[i * 12 + 3] = r2[0];
            feature_vector[i * 12 + 4] = r2[1];
            feature_vector[i * 12 + 5] = r2[2];

            feature_vector[i * 12 + 6] = r3[0];
            feature_vector[i * 12 + 7] = r3[1];
            feature_vector[i * 12 + 8] = r3[2];
        }

        feature_vector[9] = new PearsonsCorrelation().correlation(lin_x, lin_y);
        feature_vector[10] = new PearsonsCorrelation().correlation(lin_x, lin_z);
        feature_vector[11] = new PearsonsCorrelation().correlation(lin_y, lin_z);

        feature_vector[21] = new PearsonsCorrelation().correlation(gyro_x, gyro_y);
        feature_vector[22] = new PearsonsCorrelation().correlation(gyro_x, gyro_z);
        feature_vector[23] = new PearsonsCorrelation().correlation(gyro_y, gyro_z);

        feature_vector[33] = new PearsonsCorrelation().correlation(gravity_x, gravity_y);
        feature_vector[34] = new PearsonsCorrelation().correlation(gravity_x, gravity_z);
        feature_vector[35] = new PearsonsCorrelation().correlation(gravity_y, gravity_z);

        InputStream is=this.getResources().openRawResource(R.raw.model);
        BufferedReader bc = new BufferedReader(new InputStreamReader(is));

        InputStream is2=this.getResources().openRawResource(R.raw.coeff);
        BufferedReader bc2 = new BufferedReader(new InputStreamReader(is2));
        bc2.readLine(); // ignore first line

        svm_node[] nodes = new svm_node[feature_vector.length];
        for (int i = 0; i < feature_vector.length; i++){
            svm_node node = new svm_node();
            double coeff = Double.parseDouble(bc2.readLine());

            node.index = i + 1;
            node.value = feature_vector[i] / coeff;

            nodes[i] = node;
        }

        final double d = svm.svm_predict(svm.svm_load_model(bc), nodes);
        long latency = SystemClock.elapsedRealtimeNanos() / 1000L - startTimestamp;

        HttpPostData((int) d, latency);
        mHandler.post(new Runnable(){
            @Override
            public void run() {
                ((TextView)findViewById(R.id.textPredictedCategory)).setText(String.format("%d", (int) d));
                }
            });

        bc2.close();
        bc.close();
    }

    public void updateAccelUI(long timestamp /* millisecond */, float[] values, float freq){
        ((TextView)findViewById(R.id.textAccelX)).setText(String.format("%.3f", values[0]));
        ((TextView)findViewById(R.id.textAccelY)).setText(String.format("%.3f", values[1]));
        ((TextView)findViewById(R.id.textAccelZ)).setText(String.format("%.3f", values[2]));
        ((TextView)findViewById(R.id.textTimestampAccel)).setText(String.format("%d", timestamp));
        ((TextView)findViewById(R.id.textSampleRateAccel)).setText(String.format("%.2f", freq));

        Object[] temp = new Object[4];
        temp[0] = new Long(timestamp);
        temp[1] = new Double(values[0]);
        temp[2] = new Double(values[1]);
        temp[3] = new Double(values[2]);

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
        temp[1] = new Double(values[0]);
        temp[2] = new Double(values[1]);
        temp[3] = new Double(values[2]);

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
        temp[1] = new Double(values[0]);
        temp[2] = new Double(values[1]);
        temp[3] = new Double(values[2]);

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

    public static double[] calculateFeatures(double[] arr)
    {
        double sum = (double) 0.0, standardDeviation = (double) 0.0, energy = (double) 0.0;
        int length = arr.length;

        for(double num : arr) {
            sum += num;
        }

        double mean = sum/length;

        for(double num: arr) {
            standardDeviation += Math.pow(num - mean, 2);
        }

        for(double num: arr) {
            energy += Math.pow(num, 2);
        }

        energy = energy / length;

        double[] result_arr = new double[3];
        result_arr[0] = mean;
        result_arr[1] = (double) Math.sqrt(standardDeviation/length);
        result_arr[2] = energy;

        return result_arr;
    }

    public void HttpPostData(final int activity_class, final long latency) {
        // Instantiate the RequestQueue.
        RequestQueue queue = Volley.newRequestQueue(this);
        String url ="http://40.82.152.158:5000/post_activity";

        // Request a string response from the provided URL.
        StringRequest stringRequest = new StringRequest(Request.Method.POST, url,
                new Response.Listener<String>() {
                    @Override
                    public void onResponse(String response) {
                        // Display the first 500 characters of the response string.
                        Log.d(TAG(), "On Response");
                    }
                }, new Response.ErrorListener() {
                    @Override
                    public void onErrorResponse(VolleyError error) {
                        Log.d(TAG(), "On Error");
                    }
                }
        ) {
            @Override
            public String getBodyContentType() {
                return "application/x-www-form-urlencoded; charset=UTF-8";
            }

            @Override
            protected Map<String, String> getParams(){
                Map<String, String> params = new HashMap<>();
                params.put("activity", Integer.toString(activity_class));
                params.put("latency", Long.toString(latency));

                return params;
            }
        };

        // Add the request to the RequestQueue.
        queue.add(stringRequest);
    }
}
// 981. Time Based Key-Value Store
// https://leetcode.com/problems/time-based-key-value-store/

import java.util.*;

public class Solution {
    public static void main(String[] args) {
        Solution s = new Solution();
        TimeMap timeMap = new TimeMap();
        timeMap.set("foo", "bar", 1);
        System.out.println(timeMap.get("foo", 1));
    }
class TimeMap {
    private static class TimeValue {
        String value;
        int timestamp;
        public TimeValue(String value, int timestamp) {
            this.value = value;
            this.timestamp = timestamp;
        }
    }
    private Map<String, List<TimeValue>> map;
    public TimeMap() {
        map = new HashMap<>();
    }
    public void set(String key, String value, int timestamp) {
        map.computeIfAbsent(key, k -> new ArrayList<>()).add(new TimeValue(value, timestamp));
    }
    public String get(String key, int timestamp) {
        if(!map.containsKey(key)) return "";
        List<TimeValue> timeValues = map.get(key);
        int left = 0;
        int right = timeValues.size() - 1;
        while(left <= right){
            int mid = left + (right - left) / 2;
            if(timeValues.get(mid).timestamp <= timestamp){
                left = mid + 1;
            } else {
                right = mid -1;
            }
        }
        return right >= 0 ? timeValues.get(right).value : "";
    }
}
}

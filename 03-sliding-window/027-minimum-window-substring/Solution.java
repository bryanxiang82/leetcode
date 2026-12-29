// 76. Minimum Window Substring
// https://leetcode.com/problems/minimum-window-substring/

import java.util.*;

public class Solution {
    public static void main(String[] args) {
        Solution s = new Solution();
        String s1 = "ADOBECODEBANC";
        String t = "ABC";
        System.out.println(s.minWindow(s1, t));
    }
    public String minWindow(String s, String t) {
        if(s == null || t == null || s.length() < t.length())return "";
        int left = 0;
        int right = 0;
        int start = 0;
        int minLen = Integer.MAX_VALUE;
        int valid = 0;

        Map<Character, Integer> map = new HashMap<>();
        for(char c: t.toCharArray()){
            map.put(c, map.getOrDefault(c, 0) + 1);
        }
        Map<Character,Integer> windowMap = new HashMap<>();

        while( right < s.length()){
            char c = s.charAt(right);
            right++;
            if(map.containsKey(c)){
                windowMap.put(c, windowMap.getOrDefault(c, 0) +1);
                if(windowMap.get(c).equals(map.get(c))){
                    valid++;
                }
            }
            while(valid == map.size()){
                if(right - left < minLen){
                    minLen = right - left;
                    start = left;
                }
                char d = s.charAt(left);
                left++;
                if(map.containsKey(d)){
                    if(windowMap.get(d) == map.get(d)){
                        valid--;
                    }
                    windowMap.put(d, windowMap.get(d) - 1);
                }   
            }
        }
        return minLen == Integer.MAX_VALUE?"":s.substring(start, start + minLen);
    }
}

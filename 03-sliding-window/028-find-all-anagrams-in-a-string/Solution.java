// 438. Find All Anagrams in a String
// https://leetcode.com/problems/find-all-anagrams-in-a-string/

import java.util.*;

public class Solution {
    public static void main(String[] args) {
        Solution s = new Solution();
        String s1 = "cbaebabacd";
        String s2 = "abc";
        System.out.println(s.findAnagrams(s1, s2));
    }
    public List<Integer> findAnagrams(String s, String p) {
        List<Integer> result = new ArrayList<>();
        if(s == null || p == null || s.length() < p.length()) return result;

        int [] count = new int[26];
        for(char c: p.toCharArray()){
            count[c - 'a']--;
        }
        for(int i = 0; i < p.length(); i++){
            count[s.charAt(i) - 'a']++;
        }
        if(isAllZeros(count)) result.add(0);

        for(int i = p.length(); i < s.length(); i++){
            count[s.charAt(i) - 'a']++;
            count[s.charAt(i - p.length()) - 'a']--;
            if(isAllZeros(count)) result.add(i - p.length() + 1);
        }
        return result;
    }

    private boolean isAllZeros(int[] count){
        for(int c: count){
            if(c != 0) return false;
        }
        return true;
    }
}

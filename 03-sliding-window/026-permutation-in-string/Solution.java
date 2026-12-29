// 567. Permutation in String
// https://leetcode.com/problems/permutation-in-string/

import java.util.*;

public class Solution {
    public static void main(String[] args) {
        Solution s = new Solution();
        String s1 = "ab";
        String s2 = "eidbaooo";
        System.out.println(s.checkInclusion(s1, s2));
    }
    public boolean checkInclusion(String s1, String s2) {
        int[] count = new int[26];
        int len1 = s1.length();
        int len2 = s2.length();
        if(len1 > len2) return false;

        for(int i = 0; i < len1; i++){
            count[s1.charAt(i) - 'a']--;
            count[s2.charAt(i) - 'a']++;
        }
        if(isAllZeros(count)) return true;
        for(int i = len1; i < len2; i++){
            count[s2.charAt(i) - 'a']++;
            count[s2.charAt(i - len1) - 'a']--;
            if(isAllZeros(count))return true;
        }
        return false;
    }
    private boolean isAllZeros(int[] s){
        for(int c: s){
            if(c != 0) return false;
        }
        return true;
    }
}

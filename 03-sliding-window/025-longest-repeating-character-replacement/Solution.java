// 424. Longest Repeating Character Replacement
// https://leetcode.com/problems/longest-repeating-character-replacement/

import java.util.*;

public class Solution {
    public static void main(String[] args) {
        Solution s = new Solution();
        System.out.println(s.characterReplacement("AABABBA", 1));
    }
    public int characterReplacement(String s, int k) {
        int left = 0;
        int right = 0;
        int maxLength = 0;
        if(s == null || s.length() == 0) {
            return 0;
        }
        int [] count = new int[26];
        while(right < s.length()) {
            char c = s.charAt(right);
            count[c - 'A']++;
            maxLength = Math.max(maxLength, count[c - 'A']);
            if(right - left + 1 - maxLength > k) {
                count[s.charAt(left) - 'A']--;
                left++;
            }
            right++;
        }
        return right - left;
    }
}

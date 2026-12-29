// 242. Valid Anagram
// https://leetcode.com/problems/valid-anagram/

import java.util.*;

/**
 * 给定两个字符串 s 和 t ，编写一个函数来判断 t 是否是 s 的字母异位词。
 * Solution
 */
public class Solution {
    public static void main(String[] args) {
        Solution s = new Solution();
        String s1 = "anagram";
        String t = "nagaram";
        System.out.println(s.isAnagram(s1,t));
    }
    public boolean isAnagram(String s, String t) {
        if (s.length() != t.length()) {
            return false;
        }
        int [] count = new int[26];
        for (int i = 0; i < s.length(); i++) {
            count[s.charAt(i) - 'a']++;
        }
        for (int i = 0; i < t.length(); i++) {
            count[t.charAt(i) - 'a']--;
        }
        for (int i = 0; i < 26; i++){
            if (count[i] != 0){
                return false;
            }
        }
        return true;
    }
}

// 49. Group Anagrams
// https://leetcode.com/problems/group-anagrams/

import java.util.*;
/**
 * 给你一个字符串数组，请你将 字母异位词 组合在一起。可以按任意顺序返回结果列表。
 * 
 * 示例 1：
 * 输入: strs = ["eat", "tea", "tan", "ate", "nat", "bat"]
 * 输出: [["bat"],["nat","tan"],["ate","eat","tea"]]
 * 
 * 示例 2：
 * 输入: strs = [""]
 * 输出: [[""]]
 * 
 * 示例 3：
 * 输入: strs = ["a"]
 * 输出: [["a"]]
 * 
 * 示例 4：
 * 输入: strs = ["",""]
 * 输出: [["",""]]
 * 
 * 示例 5：
 * 输入: strs = ["",""]
 * 输出: [["",""]]
 * 
 * 示例 6：
 * 输入: strs = ["",""]
 * 输出: [["",""]]
 * 
 * 示例 7：
 * 输入: strs = ["",""]
 * 输出: [["",""]]
 * 
 * 示例 8：
 * 输入: strs = ["",""]
 * 输出: [["",""]]
 * 
 * Solution
 */
public class Solution {
    public static void main(String[] args) {
        
        Solution sl = new Solution();
        String [] strs = {"eat", "tea", "tan", "ate", "nat", "bat"};
        System.out.println(sl.groupAnagrams(strs));
    }
    public List<List<String>> groupAnagrams(String[] strs) {

        if (strs == null || strs.length == 0) return new ArrayList<>();
        Map<String, List<String>> map = new HashMap<>();
        for (String str : strs) {
            char [] count = new char[26];
            for (int i = 0; i < str.length(); i++) {
                count[str.charAt(i) - 'a']++;
            }
            String key = new String(count);
            map.computeIfAbsent(key, k -> new ArrayList<>()).add(str);
        }
        return new ArrayList<>(map.values());

    }

}

// 229. Majority Element II
// https://leetcode.com/problems/majority-element-ii/


import java.util.*;

public class Solution {
    public static void main(String[] args) {
        Solution s = new Solution();
        int[] nums = {3, 2, 3};
        System.out.println(s.majorityElement(nums));
    }
    public List<Integer> majorityElement(int[] nums) {
        Map<Integer, Integer> map = new HashMap<>();
        for (int num : nums) {
            map.put(num, map.getOrDefault(num, 0) + 1);
        }
        List<Integer> result = new ArrayList<>();
        for (Map.Entry<Integer, Integer> entry : map.entrySet()) {
            if (entry.getValue() > nums.length /3) {
                result.add(entry.getKey());
            }
        }
        return result;
    }
}

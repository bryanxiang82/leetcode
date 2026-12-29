// 560. Subarray Sum Equals K
// https://leetcode.com/problems/subarray-sum-equals-k/

// Given an array of integers nums and an integer k, return the total number of subarrays whose sum equals to k.
// A subarray is a contiguous non-empty sequence of elements within an array.

// Example 1:
// Input: nums = [1, 1, 1], k = 2
// Output: 2
// Explanation: The subarrays that sum to 2 are [1, 1] and [1, 1].

// Example 2:
// Input: nums = [1, 2, 3], k = 3
// Output: 2
// Explanation: The subarrays that sum to 3 are [1, 2] and [2, 3].

import java.util.*;

public class Solution {
    public static void main(String[] args) {
        Solution s = new Solution();
        int[] nums = {1, 1, 1};
        int k = 2;
        System.out.println(s.subarraySum(nums, k));
    }
    public int subarraySum(int[] nums, int k) {
        int count = 0;
        int sum = 0;
        Map<Integer, Integer> map = new HashMap<>();
        map.put(0, 1);
        for (int num : nums) {
            sum += num;
            if (map.containsKey(sum - k)) {
                count += map.get(sum - k);
            }
            map.put(sum, map.getOrDefault(sum, 0) + 1);
        }
        return count;
    }
}

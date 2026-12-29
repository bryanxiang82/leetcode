// 523. Continuous Subarray Sum
// https://leetcode.com/problems/continuous-subarray-sum/

import java.util.*;

/**
 * 523. Continuous Subarray Sum
 * https://leetcode.com/problems/continuous-subarray-sum/
 */

public class Solution {
    public static void main(String[] args) {
        Solution s = new Solution();
        int[] nums = {23, 2, 4, 6, 7};
        int k = 6;
        System.out.println(s.checkSubarraySum(nums, k));
    }

    public boolean checkSubarraySum(int[] nums, int k) {
        int sum = 0;
        Map<Integer, Integer> firstIndex = new HashMap<>();
        // Remainder 0 at index -1 is the empty prefix before the array.
        firstIndex.put(0, -1);
        for (int i = 0; i < nums.length; i++) {
            sum += nums[i];
            int mod = k == 0 ? sum : Math.floorMod(sum, k);
            Integer previous = firstIndex.get(mod);
            if (previous != null) {
                if (i - previous >= 2) {
                    return true;
                }
            } else {
                firstIndex.put(mod, i);
            }
        }
        return false;
    }
}

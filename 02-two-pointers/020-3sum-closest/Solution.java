// 16. 3Sum Closest
// https://leetcode.com/problems/3sum-closest/

import java.util.*;

public class Solution {
    public static void main(String[] args) {
        Solution s = new Solution();
        int[] nums = {-1,2,1,-4};
        int target = 1;
        int result = s.threeSumClosest(nums, target);
        System.out.println(result);
    }
    public int threeSumClosest(int[] nums, int target) {
        Arrays.sort(nums);
        int n = nums.length;
        int closest = nums[0] + nums[1] + nums[2];
        for (int i = 0; i < n-2; i++) {
            if (i > 0 && nums[i] == nums[i-1]) continue;
            int left = i+1;
            int right = n-1;
            while(left < right) {
                int sum = nums[i] + nums[left] + nums[right];
                if (sum == target) return sum;
                if ( Math.abs(sum - target) < Math.abs(closest - target)) closest = sum;
                if( sum < target) left++;
                if( sum > target) right--;
            }
        }
        return closest;
    }
}

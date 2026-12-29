// 643. Maximum Average Subarray I
// https://leetcode.com/problems/maximum-average-subarray-i/

import java.util.*;

public class Solution {
    public static void main(String[] args) {
        Solution s = new Solution();
        int[] nums = {1,12,-5,-6,50,3};
        int k = 4;
        System.out.println(s.findMaxAverage(nums, k));
    }
    public double findMaxAverage(int[] nums, int k) {
        if(nums == null || nums.length == 0 || k <= 0) return 0;
        double sum =0;
        for(int i = 0; i < k; i++){
            sum += nums[i];
        }
        double maxSum = sum;
        for(int i = k; i < nums.length; i++){
            sum += nums[i] - nums[i - k];
            maxSum = Math.max(maxSum, sum);
        }
        return maxSum / k;
        
    }
}

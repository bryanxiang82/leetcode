// 238. Product of Array Except Self
// https://leetcode.com/problems/product-of-array-except-self/

import java.util.*;
/**
 * 给你一个整数数组 nums，返回 每个元素与 nums 中其他元素的 乘积 ，而不使用除法。
 * 
 * 示例 1：
 * 输入：nums = [1,2,3,4]
 * 输出：[24,12,8,6]
 * 
 * 示例 2：
 * 输入：nums = [-1,1,0,-3,3]
 * 输出：[0,0,9,0,0]
 */
public class Solution {
    public static void main(String[] args) {
        Solution s = new Solution();
        int[] nums = {1,2,3,4};
        int[] result = s.productExceptSelf(nums);
        System.out.println(Arrays.toString(result));    
    }
    public int[] productExceptSelf(int[] nums) {
        int[] result = new int[nums.length];
        int[] left = new int[nums.length];
        int[] right = new int[nums.length];
        left[0] = 1;
        right[nums.length - 1] = 1;
        for (int i = 1; i < nums.length; i++) {
            left[i] = left[i - 1] * nums[i - 1];
        }
        for (int i = nums.length - 2; i >= 0; i--) {
            right[i] = right[i + 1] * nums[i + 1];
        }
        for (int i = 0; i < nums.length; i++) {
            result[i] = left[i] * right[i];
        }
        return result;
    }
}

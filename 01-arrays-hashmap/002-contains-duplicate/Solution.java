// 217. Contains Duplicate
// https://leetcode.com/problems/contains-duplicate/

import java.util.*;

/**
 * 给你一个整数数组 nums 。如果任一值在数组中出现 至少两次 ，返回 true ；如果数组中每个元素互不相同，返回 false 。
 * 
 * 示例 1：
 * 输入：nums = [1,2,3,1]
 * 输出：true
 * 
 * 示例 2：
 * 输入：nums = [1,2,3,4]
 * 输出：false
 */
public class Solution {
 
    public static void main(String args[]){
        Solution sl = new Solution();
        int nums [] = {1,2,3,4,3};
        System.out.println(sl.containsDuplicate(nums));
    }
    public boolean containsDuplicate(int[] nums) {
        Set<Integer> constant = new HashSet<>();
        for(int i = 0; i < nums.length; i++){
            if (!constant.add(nums[i])){
                return true;
            }
        }
        return false;
    }
}

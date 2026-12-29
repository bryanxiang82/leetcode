// 1. Two Sum
// https://leetcode.com/problems/two-sum/

import java.util.*;

/**
 * 给定一个整数数组 nums 和一个整数目标值 target，请你在该数组中找出 和为目标值 target  的那 两个 整数，并返回它们的数组下标。
 * 
 * 示例 1：
 * 输入：nums = [2,7,11,15], target = 9
 * 输出：[0,1]
 * 解释：因为 nums[0] + nums[1] == 9 ，返回 [0, 1] 。
 */
public class Solution {

    public static void main(String args[]){
        Solution sl = new Solution();
        int [] nums = {3,3};
        int target = 6;
        int [] result = sl.twoSum(nums,target);
        System.out.println(Arrays.toString(result));
    }
    public int[] twoSum(int[] nums, int target) {

        Map<Integer, Integer> map = new HashMap<>();
        for(int i = 0; i< nums.length; i++){
            int result = target - nums[i];
            if(map.containsKey(result)){
                return new int[] {i, map.get(result)};
            }
            map.put(nums[i], i);
        }
        return new int[]{};
    }
}
